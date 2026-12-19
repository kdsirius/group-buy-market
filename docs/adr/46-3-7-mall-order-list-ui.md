# ADR 46 / 3-7：商城用户订单列表游标分页与退单 UI

- **状态**：已通过（用户真实联调与页面验收通过，全仓纯内存单测 58/58 全绿：拼团侧 49 项 + 商城侧首批 9 项，关键行破坏性实验 2/2 拦截生效）
- **参考**：原文 46 / 3-7，小商城分支 `2-18-xfg-mq-consumer → 3-7-xfg-order-list`
- **边界**：仅改动 `s-pay-mall-service` 与活跃前端 `docs/dev-ops/nginx/s-pay-mall/html/`；不改动 `group-buy-service`、`common-wrench-starter` 与 DDL；不提前越界引入 `47 / 3-8` 的双服务退单 RPC、`WAIT_REFUND`、支付宝退款与退单 MQ 消费者。

## 关键架构决策与取舍

1. **纠偏游标分页排序方向，分页编排下沉 Service（纯 MVC 不透传 DTO）**：
   - 参考分支采用 `id > lastId order by id asc` 且将 `pageSize + 1` 计算与空指针风险留在 Controller；本节改为 `id < #{lastId} order by id desc limit #{pageSize}`（最新订单排最前），并在 `Order` 补齐 `id` 与 `payTime`、新增纯内部 `UserOrderPageBO`。
   - `AliPayController.queryUserOrderList` 严格拦截空请求体、空白 `userId` 与 `<= 0` 的 `lastId/pageSize`（返回 `0002`），`OrderServiceImpl` 兜底 `pageSize` 默认 `10` 与上限钳位 `50`（防单次拉爆）并多查 `1` 条计算 `hasMore` 与下一页 `lastId`。
2. **本节退单接口补齐归属隔离与行级 CAS 守卫，严守 3-7/3-8 边界**：
   - `AliPayController.refundOrder` 校验 `userId/orderId` 非空，`OrderServiceImpl.refundOrder` 按 `(userId, orderId)` 联合查单防水平越权并提前拦截 `CLOSE` 状态。
   - `pay_order_mapper.xml#refundOrder` 增加 `and status != 'CLOSE'` CAS 守卫，DAO 返回 `int` 受影响行数，仓储以 `> 0` 返回单胜者结果，杜绝并发双击双成功；外层统一 `0000`、内层 `data.success` 区分业务成败。
3. **对齐活跃前端目录与现态 Cookie/端口机制，零侵入保护已有登录与支付**：
   - 活跃前端统一维护在 `docs/dev-ops/nginx/s-pay-mall/html/`（不触碰早期 `static/html` 占位页，不抄参考分支悬空的 `test-callback.css`）。
   - 新增 `js/common.js`（沿用 `loginToken` Cookie 与 Nginx 同源/本地 `8080` 智能端口探测）及 `order-list.html / css / js`（全程 DOM API 渲染防 XSS，补齐本库 `MARKET` 状态徽标与 `payAmount != null` 防 0 元误判），仅在 `index.html` 最小增加「我的订单」跳转入口。

## 回归护栏单测（全仓 58/58 全绿）

- 在 `s-pay-mall-service` 建立首批零外部依赖单测 `OrderListAndRefundUnitTest`（9 项）：游标首/末/空页、默认与上限钳位、归属拦截、已关闭拦截、合法状态与并发 CAS 竞态及零跨服务调用、两接口 Controller 校验/映射/异常兜底、Repository 映射与 `pay_order_mapper.xml` SQL 契约静态守卫。
- **破坏性实验（2/2 拦截生效）**：① 临时移除 `OrderServiceImpl` 的 `Math.min(pageSize, MAX_PAGE_SIZE)` 上限钳位，触发上限测试失败（传参 `1000` 而非 `51`）；② 临时移除 `pay_order_mapper.xml#refundOrder` 的 `and status != 'CLOSE'`，触发 SQL 契约测试失败。

## 本地 5 分钟体感验收

1. **纯内存单测验收**：IDEA 运行 `OrderListAndRefundUnitTest`（9/9 绿），或终端切换 JDK 8 运行 `mvn -o -B clean test package`（拼团 49 + 商城 9 = 58/58 绿）。
2. **后端接口验收**（启动 MySQL 与 `SPayMallApplication` 端口 `8080`）：
   - `POST http://127.0.0.1:8080/api/v1/alipay/query_user_order_list`，Body：`{"userId":"<库中已有userId>","lastId":null,"pageSize":2}` → 预期返回 `code="0000"`、按 `id` 降序的 2 条订单、`hasMore=true`（若总单数 > 2）与末条 `lastId`；带该 `lastId` 查第 2 页不重不漏；传 `pageSize: 0` 返回 `code="0002"`。
   - `POST http://127.0.0.1:8080/api/v1/alipay/refund_order`，Body：`{"userId":"<本人userId>","orderId":"<非CLOSE单号>"}` → 第 1 次返回 `code="0000"` 且 `data.success=true`，库表 `pay_order.status` 变为 `CLOSE`；重复发第 2 次或换他人 `userId` 返回 `code="0000"` 且 `data.success=false`。
3. **前端 UI 验收**：在 IDEA 中以浏览器打开 `docs/dev-ops/nginx/s-pay-mall/html/index.html`（已扫码登录或在 F12 Application → Cookies 为当前域设置 `loginToken=<你的userId>`）：
   - 点击顶部或底部「我的订单」进入 `order-list.html`，核对最新订单排最前、状态徽标（含拼团单优惠信息）与「加载更多」游标翻页；
   - 对非 `CLOSE` 订单点击「申请退单」→ 确认弹窗 → 列表自动刷新且该单变为「已关闭」、按钮置灰禁用。
