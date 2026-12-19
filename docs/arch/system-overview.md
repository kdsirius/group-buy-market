# 系统现态架构总览（Living Spec）

> 本文件只描述**仓库当前最新真实状态**（截至 `47 / 3-8`）。每次功能迭代后必须就地同步更新，禁止保留过时描述。

## 1. 模块结构（单仓库三模块 MVC Monorepo）

| 模块 | 端口 / 产物 | 包根与核心职责 |
| --- | --- | --- |
| `common-wrench-starter` | 薄 JAR（无 repackage） | `com.sirius.wrench.dcc`（Redis Pub/Sub 动态配置中心，支持结构化消息与含冒号默认值）、`com.sirius.wrench.ratelimiter`（基于 Spring 原生 `Advisor` 的零 AspectJ 令牌桶限流 + 黑名单 + DCC 动态开关） |
| `group-buy-service` | `8091` / Fat JAR | `com.sirius`：拼团试算、人群过滤、Redis Lua 无锁锁单、支付结算、基于 `uuid` 的公共通知任务服务与 MQ 发布、完整三场景逆向退单策略（含 HTTP 接口与超时未支付扫描 Job）及消费退单 MQ 幂等恢复 Redis 锁单量 |
| `s-pay-mall-service` | `8080` / Fat JAR | `com.sirius`：微信扫码（含指纹场景绑定）、下单联动拼团锁单、支付宝/本地 Mock 双模式支付与退款、消费成团 MQ 推进履约发货、用户订单倒序游标分页、双服务退单分流与消费拼团退单 MQ 闭环（活跃前端位于 `docs/dev-ops/nginx/s-pay-mall/html/`） |

两个业务服务内部包对称：`controller` / `mq` / `job` / `service` / `repository` / `mapper` / `client` / `model`（`bo`/`dto`/`po`/`enums`）/ `config` / `common`。

## 2. 核心数据表与状态机（`group_buy_market`）

| 表名 | 关键字段与当前状态枚举 | 说明 |
| --- | --- | --- |
| `group_buy_activity` | `activity_id`, `discount_id`, `take_limit_count`, `target`, `valid_time`, `status(0创建/1生效/2过期/3废弃)`, `tag_id`, `tag_scope` | 拼团活动配置（首页试算走 30 分钟旁路缓存，锁单强校验直查 DB） |
| `group_buy_order` | `team_id`(UK), `target_count`, `complete_count`, `lock_count`, `status(0拼团中/1完成/2失败/3完成-含退单)`, `valid_start_time`, `valid_end_time`, `notify_type`, `notify_url` | 对应枚举 `GroupBuyOrderStatus`（`progress(0)` / `complete(1)` / `fail(2)` / `COMPLETE_FAIL(3)`） |
| `group_buy_order_list` | `order_id`(UK), `team_id`, `user_id`, `out_trade_no`, `biz_id`, `status(0初始创建/1消费完成/2用户退单)`, `out_trade_time` | 对应枚举 `TradeOrderStatus`（`CREATE(0)` / `COMPLETE(1)` / `CLOSE(2)`）；`out_trade_no` 无唯一索引 |
| `notify_task` | `team_id`(IDX), `notify_category`, `notify_type(HTTP/MQ)`, `notify_mq`, `notify_url`, `notify_count`, `notify_status(0初始/1完成/2重试/3失败)`, `parameter_json`, `uuid`(UK) | 一团多任务：`notify_category` 对应 `TaskNotifyCategory`，以 `uuid`（`teamId_category_outTradeNo/orderId`）防重、生成单任务锁键并精确回写状态 |

商城库 `s-pay-mall-market` 核心表 `pay_order` 状态枚举 `OrderStatus`：`CREATE` → `PAY_WAIT` → `PAY_SUCCESS` → `MARKET`（拼团单成团后）→ `DEAL_DONE` / `WAIT_REFUND`（退单处理中）→ `CLOSE`。

## 3. MQ 拓扑与 Redis Key 规范

### RabbitMQ 拓扑（`acknowledge-mode: auto`, `prefetch: 1`）

| 交换机 | Routing Key | 队列 | 生产者 → 消费者 |
| --- | --- | --- | --- |
| `group_buy_market_exchange` | `topic.team_success` | `group_buy_market_queue_2_topic_team_success` / `s_pay_mall_queue_2_topic_team_success` | `group-buy-service`（成团通知）→ 拼团侧日志监听 & `s-pay-mall-service`（`TeamSuccessMessageListener` 推进 `MARKET` 并发内部发货 MQ） |
| `group_buy_market_exchange` | `topic.team_refund` | `group_buy_market_queue_2_topic_team_refund` / `s_pay_mall_queue_2_topic_team_refund` | `group-buy-service`（退单通知）→ 拼团侧 `RefundSuccessMessageListener`（未成团幂等递增 `_recovery`、已成团跳过）& 商城侧 `RefundSuccessMessageListener`（独立队列消费：未支付仅幂等关单、已支付原路退款后关单） |
| `s_pay_mall_exchange` | `topic.order_pay_success` | `s_pay_mall_queue_2_topic_order_pay_success` | `s-pay-mall-service`（`OrderServiceImpl`）→ `s-pay-mall-service`（`OrderPaySuccessMessageListener` 推进 `DEAL_DONE`） |

### Redis Key 规范（`group-buy-service`）

- **组队无锁预占**：`group_buy_market_team_stock_{activityId}_{teamId}`（参团计数，不含开团首笔）
- **预占失败/退单恢复量**：`group_buy_market_team_stock_{activityId}_{teamId}_recovery`（正向失败回滚 TTL = `validTime + 60` 分钟；退单 MQ 恢复使用带 `1` 天 TTL 的原子自增脚本）
- **退单恢复锁单量幂等防重锁**：`group_buy_market_refund_lock_{orderId}`（`SETNX`，TTL = `30` 天，消费递增失败时释放锁并重抛触发 MQ 重试）
- **序号兜底占位**：`group_buy_market_team_stock_{activityId}_{teamId}_{occupy}`（`SETNX` 防极端冲突）
- **旁路业务缓存**：活动/折扣短 Key（`RedisCacheHelper`，30 分钟 TTL）
- **DCC 动态配置**：由 `common-wrench-starter` 统一按 `sirius.wrench.dcc.system`（`group-buy-market`）命名空间与 Pub/Sub Channel 管理
- **通知任务分布式锁**：`GroupBuyNotifyJob` 抢占 `group_buy_market_notify_job_exec`（Redisson `tryLock(3, 0, SECONDS)` 看门狗续期）
- **超时未支付退单任务分布式锁**：`TimeoutRefundJob` 抢占 `group_buy_market_timeout_refund_job_exec`（Redisson `tryLock(3, 0, SECONDS)` 看门狗续期）

## 4. 核心主链路现状

1. **首页试算**：`MarketIndexController.queryGroupBuyMarketConfig`（挂载 `@RateLimiterAccessInterceptor`）→ `MarketServiceImpl`（异步 5000ms 加载 + `ActivityRepository` 30 分钟旁路缓存 + 折扣策略计算）
2. **正向锁单**：`TradeServiceImpl.lockMarketPayOrder` → 查全状态明细（`CREATE` 复用、`COMPLETE`/`CLOSE` 拒绝）→ 试算人群校验 → 参团走 `TradeRepository.occupyTeamStock` Lua 预占 → DB 事务落库（返回 `teamId` 与 `orderId`，失败调 `recoveryTeamStock`）
3. **正向结算**：`TradeServiceImpl.settlementMarketPayOrder` → 黑名单校验 → 查单白名单 `!CREATE` 拦截 → 团有效期校验 → DB 事务更新明细（带 `status=0` CAS）、累加成团数、末笔写 `notify_task` → 委托 `ITradeTaskService.execNotifyJob(teamId)` 即时触发通知（失败由 `GroupBuyNotifyJob` → `ITradeTaskService.execNotifyJob()` 每 15 秒补偿，满 5 次置 `ERROR`）
4. **逆向退单（策略模式 + 模板方法基类 + 双触发入口）**：
   - **触发入口**：① HTTP 接口 `POST /api/v1/gbm/trade/refund_market_pay_order`（`MarketTradeController.refundMarketPayOrder` 仅承接 DTO 跨界校验与映射，严格转为 `TradeRefundBO` 调用服务层，不挂限流注解）；② 定时任务 `TimeoutRefundJob`（默认每 5 分钟由 `group-buy.job.timeout-refund.enabled/cron` 控制，空扫静默，Redisson 看门狗分布式锁防重入，单笔异常隔离）调用 `ITradeRefundService.queryTimeoutUnpaidOrderList()` 扫描 `l.status = 0 and l.out_trade_time is null and t.status = 0 and now() > t.valid_end_time limit 10` 后逐笔触发退单；
   - **核心编排**：`TradeRefundServiceImpl.refundOrder` 保持清晰线性 MVC 编排（参数校验 → 查全状态明细 → `CLOSE` 幂等返回 `REPEAT` 不查团表 → 查团表 → `RefundType.getRefundType(teamStatus, orderStatus)` 枚举策略路由）；三类策略统一继承 `AbstractRefundOrderStrategy`（固化「入口日志 → 子类 `doRefundOrder` 单事务落库写 `notify_task`（载荷统一携带 `outTradeNo`）→ 提交后经 `ThreadPoolExecutor` 异步即时派发 `topic.team_refund` 且异常隔离」模板骨架，复用 `doReverseStock`，并保留 `reverseStock` 为抽象方法防误恢复）：
   - 未支付未成团：`Unpaid2RefundStrategy` → `TradeRepository.unpaid2Refund` 更新明细 `0→2`、团 `lock_count-1` 并写入 `TRADE_UNPAID2REFUND` 任务（`type=unpaid_unlock`）；
   - 已支付未成团：`Paid2RefundStrategy` → `TradeRepository.paid2Refund` 更新明细 `1→2`、扣团 `lock_count-1` 与 `complete_count-1` 并写入 `TRADE_PAID2REFUND` 任务（`type=paid_unformed`）；
   - 已支付已成团（兼容团状态 `complete(1)` 与 `COMPLETE_FAIL(3)`）：`PaidTeam2RefundStrategy` → 按 `completeCount == 1` 判定末笔转 `fail(2)`、非末笔转 `COMPLETE_FAIL(3)`，调用 `TradeRepository.paidTeam2Refund` 单事务更新明细 `1→2`、扣团计数与状态迁移并写入 `TRADE_PAID_TEAM2REFUND` 任务（`type=paid_formed`）。
5. **退单 MQ 消费与 Redis 锁单量恢复**：`RefundSuccessMessageListener` 消费 `topic.team_refund`（空消息/畸形 JSON/非法退单类型等不可重试毒消息告警跳过；Redis 等基础设施异常重抛触发 MQ 重试）→ `TradeRefundServiceImpl.restoreTeamLockStock` 按 `RefundType.getByCode(type)` 分流 → `Unpaid2RefundStrategy` / `Paid2RefundStrategy` 调用 `TradeRepository.refund2AddRecovery`（订单级防重锁 `30 天` + `_recovery` 原子自增 `1 天` TTL），`PaidTeam2RefundStrategy` 已成团不恢复直接返回。
6. **商城用户订单列表游标分页、双服务退单分流与退款 MQ 闭环（46 / 3-7 ~ 47 / 3-8）**：
   - **订单游标分页**：`POST /api/v1/alipay/query_user_order_list`（`AliPayController` 校验入参并仅在入口转换 `QueryOrderListRequestDTO / ResponseDTO`）→ `OrderServiceImpl.queryUserOrderList`（`pageSize` 默认 `10`、上限 `50`，多查 `1` 条探路计算 `hasMore` 与末条 `lastId`，返回纯内部 `UserOrderPageBO`）→ `pay_order_mapper.xml#queryUserOrderList` 按 `user_id = #{userId}` 与 `id < #{lastId} order by id desc limit #{pageSize}` 倒序向旧翻页；
   - **双服务退单分流**：`POST /api/v1/alipay/refund_order` → `OrderServiceImpl.refundOrder` 按 `(userId, orderId)` 校验归属并拦截 `CLOSE` / `WAIT_REFUND`：普通未支付单直接本地 CAS 置 `CLOSE`；普通已支付单先 CAS 置 `WAIT_REFUND` → `IPaymentClient.doRefundOrder` 原路退款 → 成功再置 `CLOSE`；拼团未支付单先调 `GroupBuyMarketClient.refundMarketPayOrder`（兼容 `success`/`repeat`，失败抛 `AppException`）→ 本地 CAS 置 `CLOSE`；拼团已支付单先调拼团退单 → 带已支付旧状态 CAS 置 `WAIT_REFUND`（免疫极速 MQ 先置 `CLOSE` 竞态）；
   - **退单 MQ 退款闭环与双支付模式**：商城独立消费队列 `s_pay_mall_queue_2_topic_team_refund`（`RefundSuccessMessageListener` 隔离空/畸形 JSON/缺参/未知 `type` 毒消息，转纯 `TeamRefundNotifyBO` 交给 `OrderServiceImpl.handleMarketRefundNotify`）：`unpaid_unlock` 仅幂等关闭未支付单严禁退款；`paid_unformed` / `paid_formed` 幂等跳过 `CLOSE`，调用 `IPaymentClient.doRefundOrder`（默认 `alipay.mode=alipay` 走支付宝沙箱 `AlipayTradeRefundRequest`，`alipay.mode=mock` 走 `MockPaymentClient` 本地模拟）退款成功后置 `CLOSE`，可恢复异常重抛重试；
   - **活跃前端**：`docs/dev-ops/nginx/s-pay-mall/html/` 维护 `order-list.html / css / js`（纯 DOM API 渲染，完整覆盖含 `MARKET`、`WAIT_REFUND` 在内的 7 态徽标与禁用态，支持订单号一键复制）。
