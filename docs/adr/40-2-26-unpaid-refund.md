# ADR 40 / 2-26：未支付退单流程（枚举策略路由 & 正向守卫）

- **状态**：已通过（用户真实环境验证与 `TradeRefundFlowUnitTest` 10/10 全绿）
- **参考**：原文 40 / 2-26，分支 `2-26-xfg-unpaid-2-refund`
- **边界**：仅落地未支付未成团退单与策略骨架；不包含已支付退单（2-27/2-28）、`notify_task` 升级（2-28）、Redis `_recovery` 恢复（2-29）、责任链重构（2-30）及 HTTP/Job 入口（2-31）。

## 关键设计取舍与避坑

1. **枚举策略路由取代 `if/else`**：新增 `RefundType`（枚举常量类体实现 `matches(teamStatus, orderStatus)` 并绑定 Spring Bean 名），由 `TradeRefundServiceImpl` 通过构造注入的 `Map<String, IRefundOrderStrategy>` 自动分发；去除了原课程 DDD 聚合根壳子 `GroupBuyRefundAggregate`。
2. **修复原课程 4 处隐患**：
   - 去掉 `queryGroupBuyOrderRecordByOutTradeNo` 的 `status = 0` 后，正向锁单对终态 `COMPLETE`/`CLOSE` 显式抛 `E0104`（防同 `out_trade_no` 插第二行炸 `TooManyResultsException`）；
   - 正向结算改用白名单 `!CREATE` 拦截（修复参考分支漏拦 `COMPLETE`），并在 `updateOrderListStatus2COMPLETE` 补齐 `and status = 0` CAS 与退单行锁互斥；
   - 未实现的 `Paid2RefundStrategy` / `PaidTeam2RefundStrategy` 抛 `UnsupportedOperationException`（防空方法体返回假 `SUCCESS`）；
   - 团表 `unpaid2Refund` 补齐 `and lock_count + #{lockCount} >= 0` 防负值，入口补齐空参（`ILLEGAL_PARAMETER`）、查无单/团（`E0104`）与非法组合（`E0107`）。
3. **保留 `queryOrderCountByActivityId` 不排除 `status = 2`**：避免退单重锁拼出重复 `biz_id`（见 `docs/arch/invariants.md`）。

## 回归护栏单测

- `group-buy-service/src/test/java/com/sirius/test/service/trade/TradeRefundFlowUnitTest.java`（10 项纯内存 JUnit 5 用例：二维路由矩阵、未支付退单端到端、幂等 `REPEAT`、防 NPE、占位 Fail-Fast、CAS `UPDATE_ZERO`、Bean 名与 `@Transactional` 契约、锁单终态拒绝、结算白名单、Mapper XML SQL 守卫）。

## 本地 5 分钟验证步骤（IDEA）

> 本节尚无退单 HTTP 接口（2-31 暴露），使用 IDEA 单方法运行验证；请先确认连接本地测试库 `group_buy_market`。

1. **造未支付测试单**：运行 `TradeServiceLockTest.test_lockMarketPayOrder`（换成新 12 位 `outTradeNo`），SQL 确认 `group_buy_order_list.status = 0`、`group_buy_order.lock_count = N`。
2. **首次退单**：修改 `TradeRefundServiceTest.test_refundOrder` 的 `userId`/`outTradeNo` 为上步单号并运行（可按需在 `TradeRefundServiceImpl` 打断点）→ 预期返回 `behavior: SUCCESS`，SQL 确认明细 `status: 0 → 2`、团 `lock_count: N → N-1`。
3. **幂等验证**：原样再运行一次 `test_refundOrder` → 预期返回 `behavior: REPEAT`，`lock_count` 不再扣减。
4. **正向拦截**：拿已退单的同一 `outTradeNo` 运行结算或锁单测试 → 预期抛 `AppException(E0104)`，不覆写状态、不插重复行。
