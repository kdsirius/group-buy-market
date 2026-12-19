# ADR 44 / 2-30：退单策略模板方法基类重构（刻意放弃退单责任链）

- **状态**：已通过（用户验收通过，纯内存单测 42/42 全绿，关键行破坏性实验 2/2 拦截生效）
- **参考**：原文 44 / 2-30，分支 `2-30-xfg-refund-design-refactor`
- **边界**：仅重构 `group-buy-service` 退单策略层——新增 `AbstractRefundOrderStrategy` 模板方法抽象基类并重构三类具体策略；不重复修改 `notify_task`（42/2-28 已提前落地 `uuid` 补丁），不动 SQL/DDL、`common-wrench-starter` 与 `TradeRefundServiceImpl` 线性主链路。

## 关键架构决策与取舍

1. **刻意不做退单责任链（拒绝过度设计与架构割裂）**：
   - 本仓库试算（`MarketServiceImpl`）、正向锁单与结算（`TradeServiceImpl`）在 MVC 化时均已扁平化原课程规则树/责任链，只在真实多变点保留策略 + 抽象基类（如 `AbstractDiscountCalculateService`）。
   - `TradeRefundServiceImpl.refundOrder` 仅 ~45 行线性流程（参数校验 → 查明细 & `CLOSE` 幂等短路不查团表 → 查团表 → `RefundType` 策略路由），后续章节无动态插拔规则需求；强拆 7 个类不仅收益为负，参考分支还因把查团表提前塞入 `DataNodeFilter` 而破坏了 `CLOSE` 幂等不查团表的合理短路。
2. **升级为「策略模式 + 模板方法模式」（优于参考分支纯工具基类）**：
   - 新增 `AbstractRefundOrderStrategy implements IRefundOrderStrategy`，统一承载 `protected` 依赖（`tradeRepository` / `tradeTaskService` / `threadPoolExecutor`，字段名与既有单测 `ReflectionTestUtils` 完全兼容），并用模板方法 `refundOrder` 固化「入口日志 → 子类 `doRefundOrder` 本地事务落库 → 提交后异步派发 MQ」骨架，防止未来新增策略漏发通知。
   - 模板方法 `refundOrder` **不加 `final`**，兼容 Spring CGLIB 代理与 Mockito spy。
3. **异步异常隔离与防误恢复库存双红线**：
   - 修正参考分支在 `sendRefundNotifyMessage` `catch` 块中 `throw new AppException(...)` 的缺陷：异步通知异常只记含 `teamId`/`orderId`/`uuid` 的 error 日志绝不回抛，由 `GroupBuyNotifyJob` 兜底补偿。
   - 基类提供受保护 `doReverseStock` 复用 `TradeRepository.generateRecoveryTeamStockKey` 单一 Key 源，同时**刻意保持 `reverseStock` 为抽象方法不提供默认实现**，强制三类策略显式决策（未成团两策略委托 `doReverseStock`，`PaidTeam2RefundStrategy` 显式跳过 Redis）。

## 回归护栏单测（合计 42/42 全绿）

- 既有 36 项纯内存单测**零修改全绿**。
- 新增 `RefundStrategyTemplateUnitTest`（6 项）：三策略继承与字段去重契约（禁重复字段、禁覆写模板方法）、自定义子类验证模板执行顺序与非 `final` 代理兼容、空 `NotifyTaskBO` 跳过派发、异步派发异常隔离不回抛、未成团双策略复用规范 Key、已成团跳过 Redis 且基类 `reverseStock` 保持抽象。
- **破坏性实验（2/2 拦截生效）**：① `sendRefundNotifyMessage` 的 `catch` 临时回抛异常，触发 3 项异步隔离单测失败；② 基类临时增加默认 `reverseStock` 实现，触发 `test_paidFormedStrategySkipsReverseStockAndBaseKeepsReverseStockAbstract` 失败。

## 本地 5 分钟体感验收（IDEA）

> 零 DDL 与配置变更，沿用既有 `TradeRefundServiceTest` 即可验证重构后行为完全等价。

1. **纯内存单测一键验收**：在 IDEA 直接运行 `RefundStrategyTemplateUnitTest`（6/6 绿）及整个 `com.sirius.test.service.trade` 包下的 `*UnitTest`（42/42 绿）。
2. **真实环境回归（可选，任选其一）**：启动本机 MySQL / Redis / RabbitMQ，在 `TradeRefundServiceTest` 依次执行 `test_reverseStock_step1_lockFullTeam` → `test_reverseStock_step2_refundAndWaitMqRecovery`，观察控制台正常打印基类模板日志 `退单；未支付，未成团 ...`、`回调通知交易退单(未支付，未成团) ...` 与 `退单；恢复锁单量 - 未支付，未成团，恢复锁单库存 ...`，确认 Redis `_recovery` 与防重锁正常写入。
