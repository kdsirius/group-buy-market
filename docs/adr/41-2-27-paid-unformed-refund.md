# ADR 41 / 2-27：已支付未成团退单 & 抽离公共通知服务

- **状态**：已通过（用户 IDEA 真实环境验收通过，纯内存单测 21/21 全绿，破坏性实验 2/2 拦截生效）
- **参考**：原文 41 / 2-27，分支 `2-27-xfg-paid-2-refund`
- **边界**：仅落地公共通知服务 `ITradeTaskService`、`Paid2RefundStrategy`、已支付退单 DB 原子事务与本地消息表写入、`topic.team_refund` 配置与日志探针消费者；不包含 `notify_task` 升级 `uuid`/`notify_category` 与已支付已成团退单（42/2-28）、Redis 锁单量恢复（43/2-29）、责任链重构（44/2-30）及 HTTP/Job 入口（45/2-31）。

## 关键设计取舍与避坑

1. **抽离公共通知任务服务（纯 MVC）**：新增 `ITradeTaskService` / `TradeTaskServiceImpl` 承接全部 HTTP/MQ 通知派发与状态回写，迁移 `TradeServiceImpl` 结算通知与 `GroupBuyNotifyJob` 调用点并移除 `ITradeService#execSettlementNotifyJob`；保留 `notifyCount + 1 >= 5`（满 5 次失败即转 `ERROR`，修复参考分支 `> 4` 偏移）。
2. **去 DDD 壳子与双防负守卫**：`TradeRepository#paid2Refund(TradeRefundOrderBO, int, int)` 在单事务内依次执行明细 `status=1 → 2` CAS、团表 `lock_count`/`complete_count` 扣减（补齐 `status = 0 and lock_count + #{lockCount} >= 0 and complete_count + #{completeCount} >= 0` 双防负守卫，修复参考分支遗漏）及 `notify_task`（`MQ` / `topic.team_refund`）写入；任一更新 `!= 1` 抛 `UPDATE_ZERO` 回滚。
3. **事务提交后异步推送与异常收口**：`Paid2RefundStrategy` 在 `TradeRepository.paid2Refund` 返回（事务已提交）后经 `ThreadPoolConfig` 线程池异步调用 `execNotifyJob(notifyTask)`，吞掉异步异常仅打 `error` 日志（避免 `execute` 线程未捕获异常污染栈），由 `GroupBuyNotifyJob` 每 15 秒兜底补偿；剔除参考分支中 `Paid2RefundStrategy` 未使用的 `ITradePort` 死依赖。
4. **已知阶段局限（透明留痕至 42/2-28）**：本节未改 `notify_task` 表结构，仍按 `team_id` 定位/加锁/更新；同一未成团拼团若并发存在多条待发通知任务，存在按 `team_id` 批量更新的边界窗口，按路线图在 `42 / 2-28` 升级 `uuid` + `notify_category` 根治。

## 回归护栏单测（合计 21/21 全绿）

- `TradeRefundFlowUnitTest`（10 项，同步 `TradeServiceImpl` 注入字段名及移除已实现的 `Paid2RefundStrategy` 占位断言）
- `TradeTaskServiceUnitTest`（5 项：三重载与空入参防护、`SUCCESS`/`RETRY`/`ERROR`/`NULL` 状态机与 5 次阈值、`GroupBuyNotifyJob` 抢锁与释放、结算成团委派）
- `PaidUnformedRefundUnitTest`（6 项：端到端与异步 MQ 派发、明细/团表 CAS 失败 `UPDATE_ZERO` 阻断写任务、异步失败隔离、`@Transactional`/`@RabbitListener`/`application.yml` 契约、Mapper XML 双防负 SQL 守卫）

## 本地 5 分钟验证步骤（IDEA）

> 本节尚无退单 HTTP 接口（2-31 暴露），使用 IDEA 单方法运行验证；请确认本机 MySQL、Redis、RabbitMQ 已启动。

1. **造已支付未成团测试单**：运行 `TradeServiceLockTest.test_lockMarketPayOrder` 锁单（取新 12 位 `outTradeNo`，且所在团 `target_count >= 2` 保证单笔结算不成团），再运行 `TradeServiceSettlementTest.test_settlementMarketPayOrder` 结算该单；SQL 确认 `group_buy_order_list.status = 1`、`group_buy_order.status = 0`、`complete_count = M >= 1`、`lock_count = N >= 1`。
2. **执行已支付未成团退单**：将 `TradeRefundServiceTest.test_paidUnformedRefundOrder` 中的 `userId`/`outTradeNo` 改为上步单号并运行（测试内置最多等待 5 秒观察 MQ 消费）。
3. **核对预期结果**：
   - 返回 `behavior: SUCCESS`；
   - 控制台依次打印 `回调通知交易退单 result:{"waitCount":1,"successCount":1,...}` 与 `RefundSuccessMessageListener` 的 `接收消息（退单成功）:{"type":"paid_unformed","userId":...,"teamId":...,"orderId":...,"activityId":...}`；
   - SQL 确认 `group_buy_order_list.status: 1 → 2`、`group_buy_order.lock_count: N → N-1`、`complete_count: M → M-1`、`notify_task` 新增 `notify_mq = 'topic.team_refund'` 且 `notify_status = 1`、`notify_count = 1`。
4. **幂等复测**：原样再次运行 `test_paidUnformedRefundOrder` → 返回 `behavior: REPEAT`，计数不再扣减、不新增 `notify_task`。
