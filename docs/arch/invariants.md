# 核心工程不变量清单（Invariants）

> 本文件汇总全系统**严禁被后续重构或 AI 迭代破坏的核心约束与避坑铁律**。每次改代码前先核对相关条款；如有演进，同步修订本清单与对应 `*UnitTest`。

## 1. 并发锁单与 Redis 无锁预占（33 / 2-19）

- **Lua 原子预占公式不可破坏**：`TradeRepository.OCCUPY_TEAM_STOCK_LUA` 采用 `if (current + 2) > (target + recovery) then return -1; end;` 原子判断后再 `INCR`，严禁拆成先 `INCR` 再 `setAtomicLong` 回写（会引发基准错位死锁与计数倒退）。
- **释放名额必须递增 `_recovery`，严禁 `DECR` 主计数**：`DECR` 会导致新请求生成历史用过的逻辑序号，撞上旧 `SETNX` 占位 Key 导致正常用户被误拒。
- **MySQL 最终兜底**：`group_buy_order_mapper.xml#updateAddLockCount` 必须保留 `status = 0 and lock_count < target_count`，即使 Redis 重启丢 Key 也绝不超卖。

## 2. 缓存降级与查询隔离（34 / 2-20）

- **主/被动双降级缺一不可**：`RedisCacheHelper` 同时支持 DCC 开关 `cacheOpenSwitch`（`1` 为主动降级直连 DB）与 Redis 读写异常捕获（Redis 宕机时 DCC 也失灵，靠异常捕获自动回源 DB，但 DB 自身异常必须原样上抛）。
- **首页试算与锁单强校验严禁共用旁路缓存**：30 分钟 TTL 旁路缓存仅用于 `ActivityRepository.queryGroupBuyActivityDiscount`（读多写少试算页）；`TradeRepository` 锁单强校验必须直查 DB，防止活动下线后 30 分钟资损窗口。

## 3. 自研 Starter 与动态限流（35 / 2-21 & 36 / 2-22）

- **`common-wrench-starter` 保持薄 JAR**：通过 Spring Boot 2.7 `AutoConfiguration.imports` 自动装配，复用宿主 `RedissonClient`（`optional=true` + `@ConditionalOnBean`），严禁加 `spring-boot-maven-plugin repackage`。
- **防过早实例化与基础设施角色**：
  - `DccBeanPostProcessor` 须用 `static @Bean` + `ObjectProvider` 延迟获取依赖，避免提前实例化普通 Bean 跳过后处理器；
  - DCC 动态配置承载对象必须是独立普通 Bean（如 `RateLimiterDynamicSwitch`），且配置项拆分使用 `split(":", 2)` 保护含冒号默认值；
  - `RateLimiterAutoConfiguration` 注册的原生 `Advisor` 必须标注 `@Role(BeanDefinition.ROLE_INFRASTRUCTURE)`，否则会被 Spring 代理创建器过滤或引发告警；
  - 限流缓存 Key 必须包含**方法签名隔离前缀**（`compositeKey`），禁止仅用业务参数值导致跨接口串台。

## 4. 正逆向状态机、CAS 互斥与限购边界（40 / 2-26）

- **全状态查询的调用方守卫**：`group_buy_order_list_mapper.xml#queryGroupBuyOrderRecordByOutTradeNo` 已移除 `status = 0`，因此：
  - 正向锁单（`TradeServiceImpl.lockMarketPayOrder`）：仅 `CREATE(0)` 幂等复用；`COMPLETE(1)` / `CLOSE(2)` 必须显式抛 `E0104` 拒绝重锁，防止无唯一索引的 `out_trade_no` 插入多行引发 `TooManyResultsException`。
  - 正向结算（`TradeServiceImpl.settlementMarketPayOrder`）：必须用白名单 `!TradeOrderStatus.CREATE.equals(status)` 同时拦截查无此单、`CLOSE` 与重复结算 `COMPLETE`。
- **行级 CAS 互斥与防负值**：
  - 结算明细 `updateOrderListStatus2COMPLETE` 与未支付退单明细 `unpaid2Refund` 均须带 **`and status = 0`**，构成 InnoDB 行锁 CAS 互斥；
  - 团表 `unpaid2Refund` 须带 **`status = 0 and lock_count + #{lockCount} >= 0`**，防已成团被扣及 `lock_count` 变负；
  - `TradeRepository.unpaid2Refund` 在单一 `@Transactional` 内先后改明细与团表，任一影响行数 `!= 1` 抛 `UPDATE_ZERO` 回滚。
- **占位策略 Fail-Fast**：未实现的退单策略（`Paid2RefundStrategy`、`PaidTeam2RefundStrategy`）必须抛 `UnsupportedOperationException`，严禁空方法体返回假 `SUCCESS`。
- **限购计次与 `biz_id` 解耦边界**：`queryOrderCountByActivityId` 当前统计全状态并直接用于拼接 `biz_id = activityId_userId_(count+1)`；**严禁直接给该 SQL 加 `and status != 2`**（退单重锁会撞重复 `biz_id`）。若未来支持“未支付退单返还限购次数”，必须将有效限购统计与 `biz_id` 唯一序号彻底解耦。
- **回归单测保护**：以上退单与守卫红线已由 `TradeRefundFlowUnitTest`（10 项纯内存用例）锁定，严禁擅自删除或放宽断言。
