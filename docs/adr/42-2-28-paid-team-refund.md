# ADR 42 / 2-28：已支付已成团退单 & `notify_task` 升级 `uuid`

- **状态**：已通过（用户 IDEA 真实环境验收通过，纯内存单测 28/28 全绿，关键行破坏性实验 2/2 拦截生效）
- **参考**：原文 42 / 2-28，分支 `2-28-xfg-paid-team-2-refund`（并提前吸收原仓库 `master` 对 `notify_task` `uuid` 查询/更新的补丁）
- **边界**：落地 `GroupBuyOrderStatus.COMPLETE_FAIL(3)`、`TaskNotifyCategory`、`notify_task` 一团多任务 `uuid` 全链路升级、`PaidTeam2RefundStrategy` 及 `Unpaid2RefundStrategy` 退单 MQ 补齐；不包含消费退单 MQ 恢复 Redis 锁单量（43/2-29）、抽象基类与责任链重构（44/2-30）及退单 HTTP/Job 入口（45/2-31）。

## 关键设计取舍与避坑

1. **一团多任务 `uuid` 全链路一次改彻底**：修复参考分支 `2-28` 三处联动半成品缺陷——`nofify_task_mapper.xml` 两处 `select` 补齐 `notify_category, uuid`（防 `lockKey` 退化为 `..._null`）、三处 `updateNotifyTaskStatus*` 升级为 `where team_id = #{teamId} and uuid = #{uuid} and notify_status in (0, 2)`、仓储层统一透传 `uuid`；全量建表 SQL 为 `notify_task` 补 `UNIQUE KEY uq_uuid (uuid)` + `KEY idx_team_id (team_id)`。
2. **统一退单任务写入并修正参考分支复制粘贴 Bug**：在 `TradeRepository` 内抽取私有方法 `insertRefundNotifyTask` 统一构建三类退单 MQ 任务，直接修正参考分支 `unpaid2Refund` 将 `type` 误写为 `paid_formed` 的缺陷（正确写入 `unpaid_unlock`）。
3. **成团退单临界并发与防负守卫**：`PaidTeam2RefundStrategy` 按 `completeCount == 1` 判定末笔转 `fail(2)`、非末笔转 `COMPLETE_FAIL(3)`；`group_buy_order_mapper.xml` 的 `paidTeam2Refund`（`complete_count > 1`）与 `paidTeam2RefundFail`（`complete_count = 1`）均补齐 `and lock_count + #{lockCount} >= 0`；并发两人同退临界态冲突时后到者受 `UPDATE_ZERO` 回滚、重试即闭环；三类策略异步推送异常均只记日志不回抛。
4. **既有统计查询留痕**：`group_buy_order_mapper.xml#queryAllTeamCompleteCount` 仍按 `status = 1` 统计（与参考分支 2-28 保持一致），未纳入 `status = 3`，不改变首页汇总既有语义。

## 回归护栏单测（合计 28/28 全绿）

- `TradeRefundFlowUnitTest`（9 项，适配未支付退单写任务与移除已完成占位的 `PaidTeam2RefundStrategy` 异常用例，补齐 `COMPLETE_FAIL` 路由断言）
- `TradeTaskServiceUnitTest`（5 项，升级 `updateNotifyTaskStatus*` 入参为 `NotifyTaskBO` 验证同团多任务按 `uuid` 路由）
- `PaidUnformedRefundUnitTest`（6 项，补齐 `notifyCategory` / `uuid` 断言）
- `PaidTeamRefundAndNotifyUuidUnitTest`（8 项：枚举路由、非末笔转 `COMPLETE_FAIL`、末笔转 `fail`、CAS/临界冲突/非法状态拦截、异步异常隔离、未支付退单 `unpaid_unlock` MQ 校验、`uuid` 锁键与精确状态回写、三 Mapper XML 守卫与 `@Transactional` 契约）

## 本地 5 分钟验证步骤（IDEA）

> 本机已有 `group_buy_market` 库需先执行增量 DDL 升级 `notify_task` 表结构，再启动 MySQL/Redis/RabbitMQ 运行 IDEA 单方法验证。

1. **本机 MySQL 平滑升级 DDL**（避免历史行 `uuid` 为空撞唯一键）：
   ```sql
   ALTER TABLE `group_buy_order`
     MODIFY COLUMN `status` tinyint(1) NOT NULL DEFAULT '0' COMMENT '状态（0-拼单中、1-完成、2-失败、3-完成-含退单）';

   ALTER TABLE `notify_task`
     ADD COLUMN `notify_category` varchar(64) DEFAULT NULL COMMENT '回调种类' AFTER `team_id`,
     ADD COLUMN `uuid` varchar(128) DEFAULT NULL COMMENT '唯一标识' AFTER `parameter_json`;

   UPDATE `notify_task`
     SET `uuid` = CONCAT(`team_id`, '_legacy_', `id`)
     WHERE `uuid` IS NULL OR `uuid` = '';

   ALTER TABLE `notify_task`
     MODIFY COLUMN `uuid` varchar(128) NOT NULL COMMENT '唯一标识',
     ADD UNIQUE KEY `uq_uuid` (`uuid`),
     ADD KEY `idx_team_id` (`team_id`);
   ```
2. **造 2~3 人已成团数据**：锁单并结算至 `group_buy_order.status = 1`、`complete_count = lock_count = N（N >= 2）`（或核对表内已有已成团的 `group_buy_order` 与其对应 `status = 1` 明细）。
3. **依次执行非末笔与末笔退单**：修改 `TradeRefundServiceTest.test_paidFormedRefundOrder` 的 `userId`/`outTradeNo` 逐笔运行：
   - 前 `N-1` 笔：返回 `behavior: SUCCESS`，控制台打印 `回调通知交易退单(已支付，已成团)` 与 `RefundSuccessMessageListener` 收到 `type: "paid_formed"`；DB 核对明细 `1 → 2`、团 `status: 1 → 3`（后续保持 `3`）、`lock_count`/`complete_count` 各减 1、`notify_task` 每笔新增独立 `uuid` 记录且 `notify_status = 1`；
   - 第 `N` 笔（末笔）：团 `status: 3 → 2`（`fail`）、`complete_count: 1 → 0`、`lock_count: 1 → 0`、`notify_task` 再新增独立 `uuid` 记录且不影响同团前序任务。
4. **幂等复测**：对已退单的最后一笔再次运行 `test_paidFormedRefundOrder` → 返回 `behavior: REPEAT`，不再扣减计数与新增任务。
