# 拼团交易平台 — 工程协作规范（AGENTS.md）

> 本仓库采用 **Vibe Engineering 2.0（小步增量 + 自动化单测护栏 + 现态文档）** 开发模式。所有回复使用中文。

## 1. 仓库地图与架构红线

单仓库三模块 Spring Boot 2.7.12（JDK 8）MVC Monorepo：

| 路径 | 职责 / 入口 |
| --- | --- |
| `pom.xml` | 根聚合 POM（按顺序聚合以下三模块） |
| `common-wrench-starter/` | 自研轻量级 Spring Boot Starter（标准薄 JAR，包根 `com.sirius.wrench`，提供 DCC 动态配置与原生 Advisor 动态限流；**严禁加 repackage/shade**） |
| `group-buy-service/` | 拼团营销服务（`GroupBuyApplication`，端口 `8091`，库 `group_buy_market`） |
| `s-pay-mall-service/` | 商城支付对接服务（`SPayMallApplication`，端口 `8080`，库 `s-pay-mall-market`） |
| `docs/dev-ops/` | MySQL 脚本、Nginx/前端页（`group-buy/`、`s-pay-mall/`）、Docker 编排 |
| `docs/arch/` | **AI 必读现态真相文档**（`system-overview.md`、`invariants.md`），每次改动后就地同步更新 |
| `docs/adr/` | 单节极简决策与验证卡（每节 30~50 行，按需查阅） |
| `docs/learning-guide.md` | 章节进度与演进路线唯一记录 |
| `docs/branch-map.md` | 原课程章节 ↔ 参考分支对照表 |

- **严格只读区**：`reference/`、`docs/orgin-tutorial/`（已 `.gitignore` 本地保留）及原独立商城 `E:\dev\java\group-buy-market\s-pay-mall` 严禁修改；查阅参考分支仅用 `git -C reference/... diff / show`。
- **MVC 分层边界**：`controller / mq / job` → `service` → `repository / client` → `mapper / model`。禁止入口层绕过 `service` 直接写表，禁止下层反向依赖上层。
- **命名与清晰分层规范（纯 MVC，不引入 DDD 壳子）**：
  - `PO` 对应表结构；新增 `Service` 入口入参/出参与策略/仓储内部流转统一使用纯 `BO`（如 `TradeRefundBO` / `TradeRefundResultBO`）；`DTO` 仅用于 Controller / MQ / RPC 跨界传输，不向策略与仓储层透传（既有正向 `ITradeService` 保持兼容）；`VO` 仅用于前端视图对象。
  - 严禁引入原课程 DDD 缝合命名或包装壳（如 `*CommandBO`、`*Entity`、`*Aggregate`、`*EnumVO`）。
- **核心编码硬规约**：金额统一使用 `BigDecimal`（严禁 `double` / `new BigDecimal(double)`）；线程池统一复用 `ThreadPoolConfig`（禁用 `Executors`）；`equals` 常量放前面防 NPE；关键状态翻转与计数更新必须带旧状态 CAS 与下界守卫。
- **GitHub Flow 分级分支工作流（Solo Hybrid）**：`main` 永远保持最新、可构建且 CI 全绿：
  - **整节功能、重构、工程改造或涉及状态机/事务/SQL/多文件的改动**：从最新 `main` 切短生命周期分支（`feat/<章节或主题>`、`fix/<主题>`、`chore/<主题>`），完成后推送并通过 `gh` CLI 提轻量 PR，待 GitHub Actions CI 通过后合并回 `main` 并删除远程及本地已合并分支；
  - **纯文档勘误、错别字、注释或 1~2 个文件内的极小修复**：允许按需直接小步提交至 `main`（凡改动业务代码/SQL/单测，推送前须本地先跑绿 `*UnitTest`，严禁将红灯推入 `main`）。
- **安全边界**：真实 `application-local.yml`、`application-prod.yml`、`docs/natapp/config.ini` 与二进制均已 `.gitignore`，严禁入库或将密钥/密码写入文档。

## 2. 迭代工作流（小步增量，一节一步）

1. **短 Spec 对齐**：先只读调研 `git status --short`、`docs/arch/`、相关源码及原课程增量，向用户汇报**本节目标、边界、核心 20% 风险取舍与拟补 `*UnitTest` 清单**；未经用户确认不修改业务代码。
2. **AI 落盘 + 回归护栏**：获确认后按 MVC 实现业务代码（保留必要中文职责/取舍注释），并将本节核心边界沉淀为**零外部依赖的纯内存 `*UnitTest`** 存入主仓库。
3. **单测、破坏性实验与 AI 先行端到端自测（不自测通不交卷）**：运行全量构建与 `*UnitTest` 回归，并做至少 1 项关键行破坏性实验验证测试非空断言；凡涉及 HTTP / RPC / MQ / SQL / 前端交互的改动，交付前 AI 须先自行完成真实端到端自测（端口未占用时自行拉起最新 JAR 并在测后关闭、自行清理/准备本机测试交易数据、使用 `ego-browser` 真实操作页面并核对两库落表、MQ 队列与服务日志；发现问题须原地定位修复并补齐 `*UnitTest` 防复发后再复测，仅在支付宝沙箱支付/微信扫码等必须人工节点通过 `handOff` 交由用户完成该步）；全部通过后就地更新 `docs/arch/` 现态文档、写入 30~50 行 `docs/adr/` 决策卡、更新 `docs/learning-guide.md`。
4. **用户轻验收**：提供经 AI 亲手跑通的实测证据（订单号/日志/落库状态）与 5 分钟可复现验收步骤，由用户按需亲自体验或直接拍板。
5. **授权提交与推送**：提交前展示待提交文件清单（含排除项）与提交信息，经用户明确同意后执行 `git add` / `git commit`；`git push`、切分支、合并、PR / Issue（`gh` CLI 路径 `C:\Program Files\GitHub CLI\gh.exe`）须用户明确授权。

## 3. 构建、测试分层与护栏红线

- **环境**：目标 JDK 8（本机 `D:\develop\JDK\jdk8`，终端默认 JDK 21，构建前须显式切换 `JAVA_HOME`）。
- **测试分层约定（三模块 Surefire 已统一配置）**：
  - `**/*UnitTest.java`：纯内存单元测试（JUnit 5 + Mockito，零 MySQL/Redis/MQ 依赖），`mvn test` 与 GitHub Actions CI（`.github/workflows/ci.yml`）默认全量执行。
  - 现有连真实库的 `*Test.java`（`@SpringBootTest`）：不纳入默认 `mvn test`，仅由用户在确认测试数据隔离后在 IDEA 按需单方法运行。
- **验证命令**（在仓外副本或纯净环境执行，避免污染工作区）：
  ```powershell
  $env:JAVA_HOME = "D:\develop\JDK\jdk8"; $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  mvn -o -B clean test package
  ```
- **本地联调与数据库操作边界**：
  - 允许 AI 在端到端自测时直接操作本机 `127.0.0.1` 的**交易流水表**（`s-pay-mall-market.pay_order`、`group_buy_market.group_buy_order` / `group_buy_order_list` / `notify_task`）及本地 Redis 临时测试 Key，无需每次由用户手工删表或造数据；
  - 严禁擅自修改活动/折扣/商品/人群配置表（如测试确需临时变更须事先说明并在测后还原），严禁操作 `prod` 或任何非本机数据库；本地数据库密码仅在命令内存读取，严禁打印到终端输出、日志或文档。
- **护栏红线（不可违背）**：
  - **禁止静默删改旧单测**：严禁 AI 为让构建通过而偷偷删除、注释或放宽已有 `*UnitTest` 断言；若因业务变更确需修改旧断言，必须提前说明原因并获用户确认。
  - **禁止捏造结果**：汇报必须如实区分 通过 / 失败 / 跳过 / 未运行，测试条数须来自真实输出。
