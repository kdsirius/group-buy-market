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

## 4. 正逆向状态机、CAS 互斥、通知任务、限购、锁单量恢复与定时扫描边界（40 / 2-26 ~ 45 / 2-31）

- **全状态查询的调用方守卫**：`group_buy_order_list_mapper.xml#queryGroupBuyOrderRecordByOutTradeNo` 已移除 `status = 0`，因此：
  - 正向锁单（`TradeServiceImpl.lockMarketPayOrder`）：仅 `CREATE(0)` 幂等复用；`COMPLETE(1)` / `CLOSE(2)` 必须显式抛 `E0104` 拒绝重锁，防止无唯一索引的 `out_trade_no` 插入多行引发 `TooManyResultsException`。
  - 正向结算（`TradeServiceImpl.settlementMarketPayOrder`）：必须用白名单 `!TradeOrderStatus.CREATE.equals(status)` 同时拦截查无此单、`CLOSE` 与重复结算 `COMPLETE`。
- **行级 CAS 互斥与防负值**：
  - 结算明细 `updateOrderListStatus2COMPLETE` 与未支付退单明细 `unpaid2Refund` 均须带 **`and status = 0`**，已支付退单明细 `paid2Refund` 与 `paidTeam2Refund` 均须带 **`and status = 1`**，构成 InnoDB 行锁 CAS 互斥；
  - 团表 `unpaid2Refund` 须带 **`status = 0 and lock_count + #{lockCount} >= 0`**，`paid2Refund` 须带 **`status = 0 and lock_count + #{lockCount} >= 0 and complete_count + #{completeCount} >= 0`**；已成团退单 `paidTeam2Refund` 须带 **`(status = 1 or status = 3) and complete_count > 1 and lock_count + #{lockCount} >= 0`**，`paidTeam2RefundFail` 须带 **`(status = 1 or status = 3) and complete_count = 1 and lock_count + #{lockCount} >= 0`**，防并发临界态超扣及计数变负；
  - `TradeRepository.unpaid2Refund`、`paid2Refund` 与 `paidTeam2Refund` 均在单一 `@Transactional` 内完成明细/团表更新与 `notify_task` 写入，任一更新影响行数 `!= 1` 抛 `UPDATE_ZERO` 回滚。
- **一团多任务 `uuid` 与公共通知派发边界**：
  - `notify_task` 全链路（`insert`、`queryUnExecutedNotifyTaskList`、`queryUnExecutedNotifyTaskByTeamId`、`updateNotifyTaskStatusSuccess/Retry/Error`）必须完整透传 `notify_category` 与 `uuid`，且状态更新必须带 **`team_id = #{teamId} and uuid = #{uuid} and notify_status in (0, 2)`**，严禁退化为仅按 `team_id` 批量更新；
  - `NotifyTaskBO.lockKey()` 必须优先使用 `uuid`（仅在 `uuid` 为空时回退 `teamId`），防止多任务共用同一锁键或退化为 `notify_job_lock_key_null`；
  - `ITradeTaskService` / `TradeTaskServiceImpl` 统一承接成团与三类退单通知；失败阈值固定为 `notifyCount + 1 >= 5`（第 5 次失败即置终态 `ERROR`），禁止退化为 `notifyCount > 4`；
  - 三个退单策略（`Unpaid2RefundStrategy` / `Paid2RefundStrategy` / `PaidTeam2RefundStrategy`）统一继承 `AbstractRefundOrderStrategy`，由模板方法 `refundOrder`（不加 `final` 兼容 Spring CGLIB 代理）固化「本地事务落库 → 提交后经 `ThreadPoolConfig` 线程池异步调用 `execNotifyJob(notifyTask)`」骨架；异步异常只记日志绝不回抛，由 `GroupBuyNotifyJob` 兜底补偿；基类保留 `reverseStock` 为抽象方法，强制子类显式决定是否调用 `doReverseStock`。
- **限购计次与 `biz_id` 解耦边界**：`queryOrderCountByActivityId` 当前统计全状态并直接用于拼接 `biz_id = activityId_userId_(count+1)`；**严禁直接给该 SQL 加 `and status != 2`**（退单重锁会撞重复 `biz_id`）。若未来支持“未支付退单返还限购次数”，必须将有效限购统计与 `biz_id` 唯一序号彻底解耦。
- **退单 MQ 幂等恢复 Redis 锁单量红线（43 / 2-29）**：
  - **Key 单一真相源**：`_recovery` Key 必须统一调用 `TradeRepository.generateRecoveryTeamStockKey(activityId, teamId)`（`group_buy_market_team_stock_{activityId}_{teamId}_recovery`），严禁硬编码拼接导致与 `OCCUPY_TEAM_STOCK_LUA` 失配；
  - **已成团禁恢复**：`PaidTeam2RefundStrategy.reverseStock` 严禁触碰 Redis 递增 `_recovery`，仅 `Unpaid2RefundStrategy` 与 `Paid2RefundStrategy` 释放名额；
  - **防重锁 TTL 单位与拆箱守卫**：`TradeRepository.refund2AddRecovery` 订单防重锁 `group_buy_market_refund_lock_{orderId}` 须显式使用 `30L, TimeUnit.DAYS`（严禁将毫秒数误传 `TimeUnit.MINUTES`），判锁使用 `Boolean.TRUE.equals(lockAcquired)`，`_recovery` 使用带 `1L, TimeUnit.DAYS` 的原子自增防孤儿 Key；递增失败时释放锁（解锁异常不掩盖主异常）并重抛触发 MQ 重试；
  - **毒消息隔离**：`RefundSuccessMessageListener` 对空消息、畸形 JSON、非法/缺失 `type`（`ILLEGAL_PARAMETER` / `E0107`）打 error 告警确认跳过，防无死信队列无限重投；对可恢复基础设施异常必须重抛触发 MQ 重试。
- **退单 HTTP 接口、MQ 载荷与超时扫描 Job 红线（45 / 2-31）**：
  - **DTO 跨界不透传与不误挂限流**：`MarketTradeController.refundMarketPayOrder` 严格在入口将 `RefundMarketPayOrderRequestDTO` 转为 `TradeRefundBO` 并将 `TradeRefundResultBO` 映射回 `RefundMarketPayOrderResponseDTO`（空请求体/缺参拦 `ILLEGAL_PARAMETER`、`SUCCESS`/`REPEAT` 外层均返回 `0000`），不挂 `@RateLimiterAccessInterceptor`；
  - **退单 MQ 载荷必须携带 `outTradeNo`**：`TradeRefundServiceImpl.refundOrder` 须向 `TradeRefundOrderBO` 透传 `outTradeNo`，`TradeRepository.insertRefundNotifyTask` 统一写入 `parameter_json`，`TeamRefundSuccessBO` 同步兼容解析；
  - **超时扫描按团有效期 `t.valid_end_time` 判定**：`group_buy_order_list_mapper.xml#queryTimeoutUnpaidOrderList` 必须 `inner join group_buy_order t` 并带 `l.status = 0`、`l.out_trade_time is null`、`t.status = 0`、`now() > t.valid_end_time`、`limit 10`（严禁退化为单表按活动 `end_time` 判定）；`group_buy_order_mapper.xml#queryGroupBuyTeamByTeamIds` 严禁混入 `valid_end_time > now()`；
  - **Job 看门狗锁与单笔异常隔离**：`TimeoutRefundJob` 复用 `IRedisService.getLock(Constants.TIMEOUT_REFUND_JOB_LOCK_KEY)` + `tryLock(3, 0, TimeUnit.SECONDS)`，循环内单笔 `try-catch` 隔离失败绝不中断剩余批次，支持 `group-buy.job.timeout-refund.enabled/cron` 配置。
- **回归单测保护（拼团侧 49 项）**：以上正逆向、通知任务、锁单量恢复、模板基类、退单 HTTP 接口与超时扫描 Job 红线已由 `TradeRefundFlowUnitTest`（9 项）、`TradeTaskServiceUnitTest`（5 项）、`PaidUnformedRefundUnitTest`（6 项）、`PaidTeamRefundAndNotifyUuidUnitTest`（8 项）、`RefundReverseStockUnitTest`（8 项）、`RefundStrategyTemplateUnitTest`（6 项）、`RefundApiAndTimeoutJobUnitTest`（7 项）共 49 项纯内存用例锁定，严禁擅自删除或放宽断言。

## 5. 商城用户订单游标分页、本地退单与前端登录态边界（46 / 3-7）

- **游标分页倒序与拉爆防护**：`pay_order_mapper.xml#queryUserOrderList` 必须保持 `user_id = #{userId}`、`<if test="lastId != null"> and id &lt; #{lastId}</if>`、`order by id desc` 与 `limit #{pageSize}`（严禁退化为 `order by id asc`）；`OrderServiceImpl.queryUserOrderList` 须固定默认值 `10` 与上限钳位 `50`（多查 `1` 条算 `hasMore`），`AliPayController` 严格拦截 `request == null`、空白 `userId` 及 `<= 0` 的 `lastId/pageSize`，DTO 不透传至服务与仓储层。
- **退单归属校验与行级 CAS 守卫**：`OrderServiceImpl.refundOrder` 必须先按 `(userId, orderId)` 联合查询校验订单归属并拦截已 `CLOSE` 订单；`pay_order_mapper.xml#refundOrder` 必须保留 `where user_id = #{userId} and order_id = #{orderId} and status != 'CLOSE'`，DAO 返回 `int` 受影响行数并由仓储以 `> 0` 判定单胜者成功，防止并发双击退单产生双 `true`。
- **活跃前端单一入口与状态覆盖**：商城活跃静态页统一维护在 `docs/dev-ops/nginx/s-pay-mall/html/`，登录态沿用 `loginToken` Cookie，API 基地址采用 Nginx 同源/本地 `8080` 智能探测；订单页必须安全使用 DOM API 渲染（禁用 `innerHTML` 拼接业务数据）、覆盖全部 6 个 `OrderStatus`（含 `MARKET`）并判空展示 `payAmount != null ? payAmount : totalAmount`。
- **回归单测保护（商城侧 9 项，全仓合计 58 项）**：商城游标分页、参数/上限保护、退单归属与 CAS 守卫及 SQL 契约已由 `s-pay-mall-service` 的 `OrderListAndRefundUnitTest`（9 项）锁定，随 `mvn test` 与 GitHub Actions CI 自动执行。
