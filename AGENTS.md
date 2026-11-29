# 拼团项目协作规则

## ① 开始之前

- 使用中文；先执行 `git status --short`，保留用户已有改动。本地提交（`git add` / `git commit`）由代理负责，但提交前必须先向用户展示待提交文件清单（含排除文件）与提交信息，经用户明确同意后才执行提交；推送（`git push`）、切分支与合并等操作需用户单独明确授权。
- 本仓库是用户手敲的学习工程，不是让代理代做的交付工程。修改业务实现前取得用户明确授权。
- `reference/` 和 `docs/orgin-tutorial/` 只读；对照参考分支使用 `git show`、`git diff`，不切换或改写参考工作区。
- 配置中的密码、地址等仅用于本地核对，不复制到教程。实验副本与运行产物放仓库外。

## ② 仓库地图

本仓库已合并为**单仓库双服务 Spring Boot MVC Monorepo**（根 `pom.xml` 做 `<modules>` 聚合，两个独立子服务各保留 Spring Boot 2.7.12 父工程，不再使用六模块 DDD 分层）：

| 区域 | 职责 / 入口 |
| --- | --- |
| `pom.xml` | 根聚合 POM（`<packaging>pom</packaging>`，聚合 `group-buy-service` 与 `s-pay-mall-service`） |
| `group-buy-service/` | 拼团营销服务（启动类 `GroupBuyApplication`，端口 `8091`，包结构：`controller` / `mq` / `job` / `service` / `repository` / `mapper` / `client` / `model` / `config` / `common`） |
| `s-pay-mall-service/` | 商城支付对接服务（启动类 `SPayMallApplication`，端口 `8080`，合并自原 `s-pay-mall-market`，同为单模块 MVC） |
| `docs/dev-ops/nginx/` | 合并后的前端与 Nginx 配置（`group-buy/` 拼团演示页、`s-pay-mall/` 商城前端页） |
| `docs/natapp/` | 本地内网穿透说明与脱敏模板 `config.ini.example`（真实 `config.ini` 与可执行文件已 `.gitignore` 排除） |
| `docs/study` | 带练教程；写作前读取当地 `AGENTS.md` |
| `docs/learning-guide.md` | 学习进度唯一记录；每次授课、验收、续课前读取 |
| `docs/branch-map.md` | 作者学习顺序及参考分支；定位章节时读取 |
| `docs/orgin-tutorial/AGENTS.md` | 原始教程索引（仅本地保留，`.gitignore` 已排除）；备课时据此读取对应原文 |
| `reference` | 只读历史参考（原课程 DDD 实现，含拼团与商城参考仓）；进入前读取当地 `AGENTS.md` |

两个子服务内部包职责完全对称：`controller`（HTTP 入口）、`mq`（MQ 发布器/消息体/消费监听）、`job`（定时任务）、`service`（核心业务与策略）、`repository`（数据访问编排与 PO/模型转换）、`mapper`（MyBatis Mapper，XML 位于各自 `src/main/resources/mybatis/mapper`）、`client`（外部 HTTP/Redis/支付/微信客户端）、`model`（`bo`/业务模型、`dto`、`po`、`enums`，`vo` 仅用于前端视图对象）、`config` / `common`（配置、异常、响应码）。

`reference/` 与 `docs/orgin-tutorial/` 已被 `.gitignore` 整体排除，仅本地保留，不入公开 Git 仓库；两个服务统一采用 5 文件配置规范（`application.yml` 放公共配置并默认激活 `local`，`application-local-template.yml` / `application-prod-template.yml` 为脱敏模板入库；真实 `application-local.yml`、`application-prod.yml` 与 `docs/natapp/config.ini` 均已 `.gitignore` 排除）。原独立商城 `E:\dev\java\group-buy-market\s-pay-mall` 严格只读。

分层调用方向沿用经典 MVC 边界，避免反向依赖或绕层写表：

```mermaid
flowchart TD
    entry["controller / mq / job"] --> service["service"]
    service --> repo["repository / client"]
    repo --> mapper["mapper / model"]
```

触发入口（`controller` / `mq.listener` / `job`）不直接注入 DAO 绕过 `service` 写表；`repository` / `mapper` 不反向依赖 `controller` 或 `service`。

## ③ 工作模式

| 区域 | 写作者 | 代理角色 |
| --- | --- | --- |
| 后端业务代码 | 用户手敲 | 导师、定位问题、审阅；获明确授权才代写 |
| 前端页面与交互 | AI 实现，用户读关键代码 | 用户已授权直接实现；验证后简讲请求、响应、渲染链路，不要求手敲样式 |
| 教学文档与进度 | 代理 | 读原文和对应分支、核对用户真实代码、写教程并记录验证证据 |
| 参考资料 | 原作者 | 只读对照 |

流程：教程 → 用户阅读、必要练习与自测 → 代理验收 → 用户修订 → 验收通过后明确汇报结论并停下 → 代理展示待提交文件清单与提交信息，经用户同意后执行本地 Git 提交 → 用户确认继续后，才开始下一节。验收结论须区分已验证范围与未验证项；不能未核查就笼统说“代码没有问题”，也不在批改结束后自动备课或交付下一节。

## ④ 硬性规则

- 学习指南统一记录教学目标、章节边界、欠账和验收状态；其他索引与记忆只作指针，不另记一份进度。
- **架构落地原则（第 32 节起生效）**：原课程及 `reference/` 采用多模块 DDD 架构，当前两仓库均已重构为单模块 MVC 架构。后续备课与写教程**只借鉴原教程（`docs/orgin-tutorial/`）的业务内容和每节新增功能点**，不再借鉴或照搬原 DDD 项目的分层结构、事件壳子与代码写法；所有方案均按当前 MVC 架构简洁落地。模型命名严格遵守 MVC 语义：`PO` 对应表记录，`BO`/业务模型用于服务与仓储内部流转，`DTO` 用于接口/MQ 传输（嵌套子类用纯名词，不带 `VO` 后缀），`VO` 仅指返回给前端展示的视图对象。
- 先读用户真实文件再讲签名、路径与行为；以当前章节功能边界为准，不能把后续章节能力提前带入当前节。
- 章节命名及参考映射与原教程一一对应，默认按作者学习序号推进，不按小节号重排；用户明确确认的学习顺序调整以 `docs/learning-guide.md` 为准，不能用默认顺序覆盖该决定。
- 用户以 IDEA 读现有代码为主；卡住的机制另做小练习，不重抄整个项目。Java、Spring 基础随用随补。
- 每次只交付当前节；业务、库表、分层、模式、并发和事务都需结合具体场景讲清，不能只罗列类名。
- 只修改本次教学所需文件；发现历史缺口给出证据和影响，不顺手修业务代码。
- 原文含付费资料版权限制；教程为本地学习笔记，外发或公开源码、原文及其衍生材料前需核对授权。

## ⑤ 验证

- 汇报区分：通过 / 失败 / 跳过 / 未运行；测试条数必须来自实际输出。历史完成不等于本轮已验收。
- 在仓库外复制当前工程（根 `pom.xml`、`group-buy-service/`、`s-pay-mall-service/`）再构建，避免污染用户工作区。复制代码不等于隔离数据库；业务测试必须使用独立测试库及 Redis 数据范围。
- 截至本轮备课，根 POM 目标为 Java 8；终端默认 Java 为 21。优先选本机已有 JDK 8，与 IDEA 的 Project SDK、运行 JRE、Maven Runner JRE 分别核对。

在副本根目录使用的构建命令：

```bash
mvn -o -DskipTests package
```

判据：工程构建 `BUILD SUCCESS`；本命令明确跳过测试，不计为测试通过。离线依赖不足时如实记录，不自动安装或改配置。

IDEA 验证：在确认独立测试数据后，选择教程指定的单个测试方法 Debug；记录输入、分支、结果与库表前后变化。不要直接运行整个 app 测试包，部分方法会写真实数据库、变更动态开关或持续等待。

涉及实现改动的验收应在副本中构建、执行对应及全量测试并做至少一个关键行的破坏性实验；环境不具备时记录未验证项，不宣称通过。
