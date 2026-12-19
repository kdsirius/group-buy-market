# ADR 43 / 2-29：消费退单 MQ 幂等恢复 Redis 锁单量

- **状态**：已通过（用户 IDEA 真实环境三步联调验收通过，纯内存单测 36/36 全绿，关键行破坏性实验 2/2 拦截生效）
- **参考**：原文 43 / 2-29，分支 `2-29-xfg-refund-2-reverse-stock`
- **边界**：落地 `TeamRefundSuccessBO`、`RefundType.getByCode`、`RefundSuccessMessageListener` 消费分流、`ITradeRefundService.restoreTeamLockStock`、三类退单策略 `reverseStock` 差异化实现、`TradeRepository.refund2AddRecovery` 幂等恢复与正向锁单响应补齐 `teamId`；不包含抽象基类/责任链重构（44/2-30）与退单 HTTP/Job 入口（45/2-31），无数据库 DDL 变更。

## 关键设计取舍与避坑

1. **Key 单一真相源（消除前缀失配）**：参考分支使用 `group_buy_market_team_stock_key_..._recovery`，而本仓库现有 Lua 脚本读取 `group_buy_market_team_stock_..._recovery`。将 `TradeRepository.generateTeamStockKey` / `generateRecoveryTeamStockKey` 提升为 `public static` 作为唯一 Key 源，确保正向 Lua 预占与逆向恢复 100% 对齐。
2. **防重锁 TTL 单位与拆箱 NPE 修复**：修正参考分支 `setNx(lockKey, 30*24*60*60*1000L, TimeUnit.MINUTES)`（毫秒当分钟 ≈ 4931 年）为显式 `setNx(lockKey, 30L, TimeUnit.DAYS)`，锁键带命名空间 `group_buy_market_refund_lock_{orderId}`，并用 `!Boolean.TRUE.equals(lockAcquired)` 防 `null` 拆箱 NPE。
3. **`_recovery` 带 TTL 原子自增与失败解锁隔离**：复用 `IRedisService.incr(key, 1L, TimeUnit.DAYS)` 避免新建 `_recovery` 成为永不过期孤儿 Key；递增异常时在 `catch` 内安全调用 `remove(lockKey)`（内层捕获解锁异常防掩盖原异常）并重抛主异常触发 MQ 重试。
4. **毒消息与可重试异常分离**：在 `RefundSuccessMessageListener` 对空消息、畸形 JSON 与非法退单类型（`ILLEGAL_PARAMETER` / `E0107`）打 error 告警并跳过，避免无死信队列时无限重投；对 Redis 抖动等基础设施异常重抛 `RuntimeException` 触发 RabbitMQ 重试。
5. **三策略差异与 Lua 公式守恒**：`Unpaid2RefundStrategy` / `Paid2RefundStrategy` 递增 `_recovery` 释放可参团名额；`PaidTeam2RefundStrategy` 已成团仅记日志不触碰 Redis。无论退团长首笔还是参团单，DB `lock_count - 1` 与 Redis `recovery + 1` 1:1 守恒，满团退单后新人获取新逻辑序号不撞旧 `SETNX` 键。

## 回归护栏单测（合计 36/36 全绿）

- 既有 28 项单测零修改全绿（`TradeRefundFlowUnitTest` 9、`TradeTaskServiceUnitTest` 5、`PaidUnformedRefundUnitTest` 6、`PaidTeamRefundAndNotifyUuidUnitTest` 8）。
- 新增 `RefundReverseStockUnitTest`（8 项）：`RefundType.getByCode` 与非法编码拦截、未成团双策略端到端恢复及 Key/TTL 契约、已成团跳过 Redis、防重锁 `false/null` 幂等跳过、递增异常释放锁与解锁异常隔离、空参数守卫、毒消息跳过 vs 基础设施异常重试、Lua 公式 3 人团满员→退单→重复消费幂等→第 4 人补位→第 5 人拦截闭环及 `teamId` 回传。
- **破坏性实验（2/2 拦截生效）**：① `setNx` TTL 改为 `TimeUnit.MINUTES` 触发 3 项失败；② `PaidTeam2RefundStrategy.reverseStock` 误调恢复触发 `test_paidFormedReverseStockSkipsRedisRecovery` 失败。

## 本地 5 分钟验证步骤（IDEA）

> 无需执行任何 DDL；确保本机 MySQL、Redis、RabbitMQ 已启动。

1. **步骤 1（锁满 3 人团）**：运行 `TradeRefundServiceTest.test_reverseStock_step1_lockFullTeam`，记录控制台输出的 `teamId` 以及第 3 笔（`xfg43_3`）的 `outTradeNo`。
2. **步骤 2（退单触发 MQ 恢复库存）**：将第 3 笔 `outTradeNo` 填入 `test_reverseStock_step2_refundAndWaitMqRecovery` 运行，观察日志先后打印 `退单；恢复锁单量 - 未支付，未成团` 与 `订单 xxx 恢复锁单量成功`；核对 Redis 出现 `group_buy_market_team_stock_100123_{teamId}_recovery = 1`（TTL ≈ 1 天）与 `group_buy_market_refund_lock_{orderId}`（TTL ≈ 30 天）。
3. **步骤 3（第 4 人补位验证）**：将步骤 1 的 `teamId` 填入 `test_reverseStock_step3_lockRecoveredSlot` 运行，应返回锁单成功（`teamId` 一致、DB `lock_count` 恢复为 3）；若换新 `userId`（如 `xfg43_5`）再跑一次，应被 Lua 拦截抛出 `E0008`。
