# ADR 45 / 2-31：退单 HTTP 接口、MQ 载荷 `outTradeNo` 补齐与超时未支付扫描 Job

- **状态**：已通过（用户真实环境验收通过，纯内存单测 49/49 全绿，关键行破坏性实验 2/2 拦截生效）
- **参考**：原文 45 / 2-31，分支 `2-31-xfg-refund-intf-job`（并预对齐 `47 / 3-8` 小商城退单契约）
- **边界**：仅改动 `group-buy-service` 触发层、退单服务/仓储/Mapper 与定时任务配置；不改动 `common-wrench-starter`、`s-pay-mall-service`、DDL 表结构与正向交易链路。

## 关键架构决策与取舍

1. **退单 HTTP 接口守住纯 MVC 分层且不挂限流**：
   - `MarketTradeController` 新增 `POST /api/v1/gbm/trade/refund_market_pay_order`，DTO（`RefundMarketPayOrderRequestDTO` / `ResponseDTO`）仅在入口做协议转换与参数校验（补齐 `request == null` 防 NPE），向 `ITradeRefundService` 严格透传 `TradeRefundBO`。
   - `SUCCESS` 与幂等 `REPEAT` 均返回外层 `0000`，内层 `data.code/info` 区分 `success/repeat`；不挂载面向 C 端试算的 1 QPS 黑名单限流注解，避免误伤服务端重试与用户多单退单。
2. **修正参考分支超时扫描 SQL 的时间语义陷阱**：
   - 本库 `group_buy_order.valid_end_time` 表示拼团组队有效期（15 分钟，与正向结算校验一致），而 `group_buy_order_list.end_time` 存的是活动结束时间（数月）；照搬参考分支单表 `now() > end_time` 会导致超时锁单无法及时回收（且参考 SQL 存在重复列 `source, channel`）。
   - 改为 `group_buy_order_list l inner join group_buy_order t on t.team_id = l.team_id`，带 `l.status = 0 and l.out_trade_time is null and t.status = 0 and now() > t.valid_end_time order by l.id asc limit 10`（`t.status = 0` 同时防止脏数据占满 `limit 10` 窗口）；新增通用批量查团 `queryGroupBuyTeamByTeamIds`（严禁混入 `valid_end_time > now()`）。
3. **单点补齐 `outTradeNo` 与 `TimeoutRefundJob` 生产级守卫**：
   - 在 `TradeRefundOrderBO`、`TeamRefundSuccessBO` 及 `TradeRepository.insertRefundNotifyTask` 补齐 `outTradeNo`，三类退单 MQ 载荷一次齐备，零破坏既有 42 项单测，直接承接后续 `47/3-8` 小商城退款对接。
   - `TimeoutRefundJob` 对齐 `GroupBuyNotifyJob` 规范：注入 `IRedisService`、看门狗模式 `tryLock(3, 0, TimeUnit.SECONDS)`、循环单笔 `try-catch` 隔离失败、空扫描静默（仅 `debug`），并通过 `group-buy.job.timeout-refund.enabled/cron`（默认 `true` / `0 */5 * * * ?`）支持本地开发按需覆写。

## 回归护栏单测（合计 49/49 全绿）

- 既有 42 项纯内存单测**零修改全绿**。
- 新增 `RefundApiAndTimeoutJobUnitTest`（7 项）：Controller `SUCCESS`/`REPEAT` 与 DTO→BO 映射、参数校验/异常码透传/无误挂限流、三策略 MQ 载荷 `outTradeNo` 透传与旧消息兼容、超时查询仓储去重组装与孤立明细保护、Job 开关/看门狗锁/异常释放、Job 单笔异常隔离、Mapper XML SQL 契约守卫。
- **破坏性实验（2/2 拦截生效）**：① 临时注释 `insertRefundNotifyTask` 的 `outTradeNo` 写入，触发载荷测试失败；② 临时移除 `TimeoutRefundJob` 循环内 `try-catch`，触发单笔异常隔离测试失败（仅执行 2/3 次）。

## 本地 5 分钟体感验收（Apifox / Postman + IDEA）

1. **纯内存单测一键验收**：在 IDEA 运行 `RefundApiAndTimeoutJobUnitTest`（7/7 绿）及 `com.sirius.test.service.trade` 下全部 `*UnitTest`（49/49 绿）。
2. **退单 HTTP 接口验收**（启动 MySQL / Redis / RabbitMQ 与 `GroupBuyApplication` 端口 `8091`）：
   - 先用 `TradeRefundServiceTest.test_reverseStock_step1_lockFullTeam` 或锁单接口生成一笔未支付锁单（记录 `userId`、`outTradeNo`、`teamId`）；
   - `POST http://127.0.0.1:8091/api/v1/gbm/trade/refund_market_pay_order`，Body：
     `{"userId":"xfg03","outTradeNo":"<你的单号>","source":"s01","channel":"c01"}`
   - 预期第 1 次返回 `code="0000"` 且 `data.code="success"`，查 `notify_task.parameter_json` 已包含 `"outTradeNo"` 字段；重复发第 2 次返回 `code="0000"` 且 `data.code="repeat"`。
3. **超时未支付扫描 Job 验收**：
   - 将测试团 `group_buy_order.valid_end_time` 改为过去时间（保持 `group_buy_order.status = 0` 且明细 `status = 0`、`out_trade_time IS NULL`）；
   - 方式 A：在 IDEA 运行 `TradeRefundServiceTest.test_queryTimeoutUnpaidOrderList2Refund`；方式 B：在 `application-local.yml` 临时覆盖 `group-buy.job.timeout-refund.cron: "0 */1 * * * ?"` 等待整分触发，观察日志打印 `超时退单定时任务执行完成 total:1 success:1 repeat:0 fail:0` 且明细状态转为 `2`、团 `lock_count - 1`、Redis `_recovery + 1`。
