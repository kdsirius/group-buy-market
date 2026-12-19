# ADR 47 / 3-8：双服务退单与退款 MQ 闭环对接

- **状态**：已通过（真实双服务 + RabbitMQ + 支付宝沙箱支付与原路退款 `fundChange=Y` 端到端验收通过，全仓纯内存单测 70/70 全绿：拼团侧 49 项 + 商城侧 21 项；关键行破坏性实验 2/2 拦截生效）
- **参考**：原文 47 / 3-8，小商城分支 `3-7-xfg-order-list → 3-8-xfg-refund-intf-mq`
- **边界**：仅改动 `s-pay-mall-service` 与活跃前端 `docs/dev-ops/nginx/s-pay-mall/html/`；`group-buy-service` 在 45/2-31 已完备退单接口与 MQ `outTradeNo` 载荷，本节零修改；不改动 `common-wrench-starter` 与 DDL。

## 关键架构决策与取舍

1. **商城退单 2×2 分流与 `WAIT_REFUND` 防倒退 CAS 守卫**：
   - `OrderStatus` 新增 `WAIT_REFUND`；`OrderServiceImpl.refundOrder` 拦截 `CLOSE`/`WAIT_REFUND` 并严格按「普通单/拼团单 × 未支付/已支付」分流，杜绝参考分支对普通单无脑调拼团与静默吞异常的问题：普通未支付单直接本地关单；普通已支付单先 CAS 抢占 `WAIT_REFUND` → 渠道退款 → 置 `CLOSE`；拼团未支付单先调拼团退单 → 本地置 `CLOSE`；拼团已支付单先调拼团退单（兼容 `success`/`repeat`，失败抛 `AppException` 不卡死本地状态）→ CAS 置 `WAIT_REFUND`。
   - `pay_order_mapper.xml#markOrderWaitRefund` 带 `status in ('PAY_SUCCESS', 'MARKET', 'DEAL_DONE')` 旧状态守卫，彻底免疫「拼团发出的极速 MQ 先完成退款置 `CLOSE`，随后退单主线程将其倒退回 `WAIT_REFUND`」的竞态。
2. **RabbitMQ 独立队列拓扑与毒消息/幂等防双退**：
   - `application.yml` 声明商城独立队列 `s_pay_mall_queue_2_topic_team_refund` 绑定 `group_buy_market_exchange` / `topic.team_refund`，严禁与拼团侧共用队列抢消息。
   - `RefundSuccessMessageListener` 隔离空/畸形 JSON/缺必填/未知 `type` 毒消息并转为纯内部 `TeamRefundNotifyBO` 交付 `OrderServiceImpl.handleMarketRefundNotify`：`unpaid_unlock`（含拼团超时自动退单）仅幂等关闭未支付单严禁退款；`paid_unformed` / `paid_formed` 对已 `CLOSE` 幂等跳过防双退，退款失败或通道异常重抛触发 MQ 重试且绝不置 `CLOSE`。
3. **支付/退款双模式收敛、Retrofit2 宽容反序列化与不引入测试后门**：
   - `IPaymentClient` 统一收敛预下单与 `doRefundOrder`：`alipay.mode=alipay`（默认）激活 `AlipayClient`（`AlipayTradeRefundRequest`）与 `NoPayNotifyOrderJob`；`alipay.mode=mock` 激活 `MockPaymentClient` 实现无沙箱端到端联调。
   - 端到端实测发现拼团锁单响应已返回 `teamId` 而商城旧 DTO 缺失，且 `Retrofit2Config` 默认开启 `FAIL_ON_UNKNOWN_PROPERTIES` 导致开团反序列化抛出 `UnrecognizedPropertyException`（`IOException` 子类）被误报连接失败；同步补齐 `LockMarketPayOrderResponseDTO.teamId` 并在 `Retrofit2Config` 显式关闭 `FAIL_ON_UNKNOWN_PROPERTIES`。
   - 不引入参考分支 `test-callback.html` 及无鉴权 `active_pay_notify` 后门接口；前端 `order-list` 补齐 `WAIT_REFUND`（「退单处理中」）琥珀徽标、禁用按钮态与纯 DOM 订单号一键复制。

## 回归护栏单测（全仓 70/70 全绿）

- 拼团侧 49 项零修改全绿；商城侧既有 `OrderListAndRefundUnitTest`（9 项）仅将 1 处测试样本由 `MARKET` 调整为 `PAY_WAIT` 以继续守护普通未支付单零跨服务调用。
- 新增 `OrderRefundClosedLoopUnitTest`（12 项）：覆盖 `WAIT_REFUND`/`CLOSE` 拦截、2×2 退单分流与极速 MQ 竞态、`GroupBuyMarketClient.refundMarketPayOrder` 契约与错误、MQ 毒消息隔离、`unpaid_unlock` 零退款关单、`paid_unformed`/`paid_formed` 退款幂等与重试、Alipay/Mock 双模式退款、Mapper CAS/独立队列拓扑静态守卫及 Retrofit2 宽容反序列化。
- **破坏性实验（2/2 拦截生效）**：① 临时注释 `handlePaidMarketRefundNotify` 的已 `CLOSE` 幂等跳过守卫，触发 `test_refundMqListener_paidRefund_successIdempotentAndRetryOnError` 失败；② 临时移除 `pay_order_mapper.xml#markOrderWaitRefund` 的 `status in (...)` CAS 条件，触发 `test_mapperRepositoryAndMqTopologyContract` 失败。

## 本地 5 分钟体感验收

1. **纯内存单测一键验收**：在 IDEA 运行 `OrderRefundClosedLoopUnitTest`（11/11 绿）与 `OrderListAndRefundUnitTest`（9/9 绿），或终端切 JDK 8 执行 `mvn -o -B clean test package`（69/69 全绿）。
2. **双服务端到端退单退款联调**（启动 MySQL / Redis / RabbitMQ、`GroupBuyApplication` 8091 与 `SPayMallApplication` 8080；无沙箱环境时可在本地 `application-local.yml` 配置 `alipay.mode: mock`）：
   - **未支付拼团单退单**：在首页发一笔拼团单（`pay_order.status = PAY_WAIT`），进入 `order-list.html` 点击「申请退单」→ 观察拼团库 `group_buy_order_list.status = 2`、团 `lock_count - 1`、Redis `_recovery + 1`，商城 `pay_order.status` 立即变为 `CLOSE` 且无资金退款日志。
   - **已支付拼团单退单 + MQ 退款闭环**：选一笔已支付拼团单（`PAY_SUCCESS`/`MARKET`/`DEAL_DONE`，拼团明细 `status = 1`），点击「申请退单」→ 观察拼团退单成功发 MQ → RabbitMQ 控制台确认存在独立队列 `s_pay_mall_queue_2_topic_team_refund` 且消息被消费 → 商城日志打印 `[MOCK支付] 本地模拟退款成功`（或 `支付宝退款成功`）且 `pay_order.status` 最终转为 `CLOSE`（若暂停消费可清晰看到页面呈现琥珀色「退单处理中」徽标与禁用按钮）。
   - **普通已支付单退单**：选一笔 `market_type = 0` 且已支付的订单点击「申请退单」→ 不请求拼团服务，直接走 `IPaymentClient.doRefundOrder` 退款并置 `CLOSE`。
