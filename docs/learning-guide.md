# 学习指南（跟课复现）

- 原文：`docs/orgin-tutorial/`（48 节，按作者学习序号）
- 参考代码：`reference/group-buy-market`、`reference/s-pay-mall-ddd-market`
- 章节↔分支：`docs/branch-map.md`
- 自己的实现：本仓库 `com.sirius` 包，按节独立提交

## 进度

已完成带练：**25 / 3-3 小商城对接营销锁单**。2026-11-06接手已实查两仓库工作区干净、分支均main，3-3提交为拼团 `a59864f`、商城 `bf40698`，不重开已确认验收。当前已完成 **26 / 3-4 小商城对接营销结算（本节范围已通过）**：2026-11-06读用户真实两侧实现并在全新仓库外副本复验，用户确认V1–V5已做，原V6取消且不记欠账。2026-11-06后续规则整理时已实查两仓库分支为main、3-4提交为拼团 `a4440bb`、商城 `6d7a0ea`；26节教程在2026-11-06本次3-5接手时已确认被Git跟踪，不据旧工作区快照重开业务验收。当前已完成 **27 / 3-5 小商城UI与接口对接（本地模拟支付范围已通过，2026-11-08）**：用户明确确认“测试完毕，链路打通了”，代理已读两仓真实增量与独立模拟Controller，并在全新商城副本构建、隔离检查及破坏实验通过；不重开用户确认的链路验收。支付宝沙箱持续SYSTEM_ERROR，真实支付及平台回调保留补验，不把模拟当实际付款。2026-11-08调整顺序时已实查两仓main且干净，3-5提交为拼团 `e7d061e`、商城 `8fceed7`。用户明确同意先功能、后集中部署：30 / 2-16已按本节范围通过；31 / 2-17已按本节范围通过并提交 `e7d2428`，当前已完成 **32 / 2-18 消费MQ结算消息（本节范围已通过并已提交 `a6fe976` / 原商城 `b578d19`，随后于 2026-11-29 合并为单仓库双服务 Monorepo）**；28 / 4-2暂缓；21–23环境准备按实际需要补，24/28/48部署内容在功能完成后集中处理，详见下方“学习顺序调整”。

**当前节29 / 3-6（2026-11-08，已通过本节范围）**：用户已确认仅学习指纹与扫码ticket绑定，仍须微信扫码；不做指纹游客入口或用户切换功能，沿用控制台切换已有人群用户的本地交易测试。用户完成后端手敲并确认真实验证符合预期，代理复核真实代码、仓外JDK8构建和16项登录场景契约；本节通过不等于生产级认证、全量测试或多实例验证。具体证据与边界见下方29节记录。

**当前节30 / 2-16（2026-11-08，已通过本节范围）**：已核对两仓提交门槛、原文、拼团参考分支 `2-16-250208-xfg-rabbitmq`、商城对应参考提交及当前真实 POM/配置/监听结构。用户已手敲完成并重启两套应用，用真实 RabbitMQ 完成5条消息的双队列消费验证，结果符合预期；复审确认两仓根 POM 已将 AMQP 版本对齐 Spring Boot 2.7.12，两个工程均已删除无效的 `spring.rabbitmq.template.delivery-mode`，消息持久化由 `EventPublisher` 的 `MessageDeliveryMode.PERSISTENT` 设置。核心监听/发布代码与拓扑通过本节验收。全量 JDK8 Maven 构建因仓库缓存环境未完成，破坏性实验未运行；因此本节通过仅代表“RabbitMQ基础拓扑、字符串发布和双队列消费”范围，不代表全工程构建、消息幂等、失败补偿或生产级可靠投递。当前不提前进入32、不部署、不改原商城。

**当前节31 / 2-17（2026-11-14，已通过本节范围并已提交）**：用户确认已手敲完成并完成本节测试，拼团提交为 `e7d2428`；代理读取真实改动，确认通知类型从锁单 DTO 经过领域值对象、`group_buy_order`、`TradeSettlementRuleFilterBackEntity`、`notify_task` 和 `TradePort` 透传到已有 `EventPublisher`，消息体包含 `teamId` 与 `outTradeNoList`，发送失败返回 `error` 并进入通知任务重试路径。用户真实 MQ 结算属于用户确认，未取得本轮具体日志和测试条数，不冒充代理亲验；代理在仓外副本完成静态消息链路契约检查，破坏 `TradePort` 消息体后契约按预期失败，恢复后哈希一致且契约重新通过。JDK8 Maven package 与全量 test 均在 Maven resources plugin 2.5 离线缓存来源不匹配处停止，未进入编译或测试执行；因此本节通过仅代表通知配置透传、结算任务生成、MQ 发布路由和失败状态边界，不代表全工程构建、全量测试、消息确认、消费者幂等或跨服务事务。第31节 SQL 全量快照已在提交中补齐通知字段。当前不提前进入32、不部署、不改商城业务。

**当前节32 / 2-18（2026-11-29，已通过本节范围并已提交）**：两仓库均已完成单模块 MVC 重构；开课期间经用户确认并授权，拼团仓已先完成 `b18316b` 根源治理（将原 DDD 遗留的 12 个 `model.vo` 迁移为 `model.bo`，并将锁单请求协议清理为 `LockMarketPayOrderRequestDTO.NotifyConfig`）。商城对接仓 `s-pay-mall-market`（基准 `14d3ac6`）由用户按纯 MVC 教程完成全部手敲与 V1–V4 真实验证：① 锁单切换 MQ（`LockMarketPayOrderRequestDTO.NotifyConfig` + `GroupBuyMarketClient`）；② 消费拼团成团 MQ（`TeamSuccessMessageListener` → `OrderServiceImpl.changeOrderMarketSettlement` 推 `MARKET`）；③ 商城内部发货 MQ（`s_pay_mall_exchange` / `topic.order_pay_success`：`OrderPaySuccessMessage` + `RabbitMessagePublisher` + `OrderPaySuccessMessageListener` → `GoodsServiceImpl.changeOrderDealDone` 推 `DEAL_DONE`，替换原同步直调）。代理已逐文件审阅真实改动，并在仓库外副本用 JDK 8 离线构建通过（59 主源码 + 2 测试源码 `BUILD SUCCESS`），执行 10 项隔离验收测试全部通过（10/10），2 项关键行破坏性实验（普通单发 MQ 移入 `if` 内、成团监听器吞异常）均按预期失败，逐字节哈希恢复后 `clean test` 10/10 重新通过。用户完成 3 项小整理后经确认由代理提交拼团 `a6fe976` 与原商城 `b578d19`。随后经用户确认，于同日将两服务以对称单仓库 Monorepo 合并至本仓库（`group-buy-service/` 启动类 `GroupBuyApplication` + `s-pay-mall-service/` 启动类 `SPayMallApplication`，根聚合 `pom.xml`，合并前端至 `docs/dev-ops/nginx/{group-buy,s-pay-mall}/`，统一两服务 5 文件 `application*.yml` 规范，`docs/natapp/` 脱敏模板入库，并移除 `docs/orgin-tutorial/` 与私有配置的 Git 跟踪）。本节通过仅代表本节双 MQ 消费链路、协议契约、条件状态幂等与 AUTO 重投边界，不代表全量 `@SpringBootTest`、死信队列/重试上限、多实例并发压测或跨服务分布式事务。2-19、退款与部署明确排除。

对接工程已合并为本单仓库双服务 Monorepo（`group-buy-service/` 端口 8091 + `s-pay-mall-service/` 端口 8080，分别连接独立数据库 `group_buy_market` 与 `s-pay-mall-market`）；原 `E:\dev\java\group-buy-market\s-pay-mall` 严格只读。真实联调完成属于用户确认，代理的编译、探针和未验证范围见下表，不混称代理已连库实测。历史3-2记录的 `4e69f5c` 非当前HEAD祖先，但接手时前端文件与其一致、内容见于 `e701f71`，不据此推断代码缺失。

| 学习序号 | 小节 | 状态 |
| --- | --- | --- |
| 1–3 | 1-1 ~ 1-3 系统设计 | 未记录 |
| 4 | 2-1 初始工程搭建 | 完成 |
| 5 | 2-2 试算模型抽象模板设计 | 完成 |
| 6 | 2-3 多线程异步数据加载 | 完成 |
| 7 | 2-4 策略模式优惠折扣计算 | 完成 |
| 8 | 2-5 人群标签数据采集 | 完成 |
| 9 | 2-6 拆分库表关联关系 | 完成 |
| 10 | 2-7 人群标签节点过滤 | 完成 |
| 11 | 2-8 动态配置开关操作 | 完成 |
| 12 | 2-9 拼团交易营销锁单 | 完成 |
| 13 | 2-10 责任链抽象模板设计 | 完成 |
| 14 | 2-11 交易规则责任链过滤 | 完成 |
| 15 | 2-12 拼团组队结算统计 | 完成 |
| 16 | 2-13 交易结算责任链过滤 | 已通过（本节范围） |
| 17 | 2-14 拼团回调通知任务 | 已通过（本节已验证范围，已提交） |
| 18 | 3-1 DeepSeek设计拼团UI | 已通过（静态交互范围，已提交；前端小修待提交） |
| 19 | 2-15 根据UI展示封装接口 | 已通过（本节已验证范围，已提交） |
| 20 | 3-2 DeepSeek处理UI与接口对接 | 已通过（真实联调截图验收，已提交） |
| 21–24 | 0-1~0-3 环境安装及4-1第1阶段部署 | 跳过（需要时补；24对应tag-v1.0部署快照） |
| 25 | 3-3 小商城对接营销锁单 | 已通过（本节范围；两个仓库提交已核对） |
| 26 | 3-4 小商城对接营销结算 | 已通过（用户确认V1–V5；业务提交a4440bb / 6d7a0ea已核对，教程已跟踪） |
| 27 | 3-5 小商城UI与接口对接 | 已通过（本地模拟支付链路；真实支付宝待恢复补验；提交e7d061e / 8fceed7已核对） |
| 28 | 4-2 第2阶段部署云环境 | 未开始（用户确认后移，功能完成后集中处理） |
| 29 | 3-6 浏览器指纹无痕登录 | 已通过（本节范围；两仓提交待用户执行） |
| 30 | 2-16 引入RabbitMQ分布式多端消费 | 已通过（本节范围；真实 RabbitMQ 双队列消费已由用户验证） |
| 31 | 2-17 发送MQ结算消息 | 已通过（本节范围；真实 MQ 结算由用户确认；拼团提交 e7d2428） |
| 32 | 2-18 消费MQ结算消息 | 已通过（本节范围；已提交 `a6fe976` / 原商城 `b578d19`，随后合并单仓库） |
| 33 | 2-19 独占锁和无锁化场景运用 | 已通过（本节范围；已提交 `1facc9c`） |
| 34 | 2-20 函数式数据缓存和降级到DB处理 | 已通过（本节范围；已提交 `caa801d`） |
| 35 | 2-21 引入扳手工程 | 已通过（本节范围；已提交 `a8ce9fe`） |
| 36 | 2-22 动态限流配置 | 已通过（本节范围；已提交 `24079fa`） |
| 37–47 | 后续功能章节 | 未开始 |
| 48 | 4-3 第3阶段部署云环境 | 未开始（最终集中部署） |

上表是此前的历史完成记录，不代表本轮带练已验收。本文件是学习进度的唯一记录，`git log` 用于核对实现历史；授课及验收后更新这里，记忆仅保留指针。

### 学习顺序调整（2026-11-08用户确认）

- **先完成功能，最后集中部署。** 支付宝沙箱当前阻塞真实支付验收，阶段部署还会增加反复打包、部署和回归成本；这不是认定技术上无法部署，而是用户明确选择的学习节奏。
- **29 / 3-6已完成；下一节30 / 2-16 → 31–47按作者顺序 → 最后集中处理24 / 4-1、28 / 4-2、48 / 4-3。** 28节暂缓不是遗漏或验收完成；其余功能章节不自行重排，不抢先2-17、2-18或退款。
- 教程文件名、作者学习序号、小节号和参考分支映射全部保持原样，不将29改名为28，不回改旧教程；branch-map保留作者原顺序，本节接手以本指南的用户调整为准。
- 最终面向功能完整版本做一次完整部署，覆盖三个阶段的必要知识和差异，不机械重复部署三遍；21–23环境准备在确有需要时补。部署前重新确认隔离目标与授权，不覆盖原商城或其既有云服务。
- 期间按已通过的本地模拟支付范围继续学习；支付宝恢复后就近补验真实支付，不必等最终部署。退款等后续能力出现时单独评估模拟边界，不默认当前模拟确认已覆盖退款。
- 当前Mock入口只能本机local演练，不为集中部署解除隔离。最终若沙箱仍不可用，重新讨论可验证的部署范围，不公开无认证的模拟付款接口，也不将模拟结果记为真实支付通过。

### 本轮带练进度

| 教学单元 | 对应原文 | 状态 | 验证与欠账 |
| --- | --- | --- | --- |
| [截至 2-12 的拼团业务串联复习](study/00-截至2-12-拼团业务串联复习.md) | 学习序号 01–15 / 1-1 至 2-12 | 已通过 | 核心口述验收通过：计数正确，责任链短路经纠偏；用户补答能解释旧状态条件不满足时不能重复计数。仅代表本轮阅读理解验收，不代表工程运行验收。原构建失败、3 项机制探针通过；DB 集成与并发实验仍未运行 |
| [16 / 2-13 交易结算责任链过滤](study/16-2-13-交易结算责任链过滤.md) | 学习序号 16 | 已通过 | 用户报告五项绿；已读其手敲真实文件，在新项目外副本复跑 JUnit：OK (5 tests)，时间边界破坏后1项按预期失败，还原与源文件一致后5项通过。口述正确。用户截图显示同单明细0→1、支付时间落库、团完成量0→1而锁单量仍1，保存15分钟团窗口。仅验收规则与单笔正向路径，不代表全工程、全量测试、回滚或并发通过 |
| [17 / 2-14 拼团回调通知任务](study/17-2-14-拼团回调通知任务.md) | 学习序号 17 | 已通过 | 已读用户真实实现；口述经补充后通过。项目外当前代码局部编译通过，用户11项教学测试（旧5+新6）与3项额外验收测试共14项通过；额外覆盖即时通知顺序、仅最后一人建任务、任务JSON/地址映射。第五次边界破坏触发用户测试预期失败，恢复逐字节一致后14项通过。地址贯通、事务注解及状态SQL静态核对未见本节必改项。仅为本节已验证范围，不代表完整构建、全量测试、真实HTTP/Redis/调度/事务回滚或并发通过。用户已提交33a9591并明确要求继续 |
| [18 / 3-1 DeepSeek设计拼团UI](study/18-3-1-DeepSeek设计拼团UI.md) | 学习序号18 | 已通过 | 提交365b080已确认；口述经补充服务端会话/令牌可信性后通过。真实文件简审发现残留必填密码框，按用户前端授权移除并加模拟说明；修改版在项目外浏览器验证空白拦截、登录跳转、40元模拟弹窗、完成提示和关闭，Fetch/XHR为0。仅静态交互通过，未接后端；前端小修尚未提交 |
| [19 / 2-15 根据UI展示封装接口](study/19-2-15-根据UI展示封装接口.md) | 学习序号19 | 已通过 | 本节代码复验通过：真实ActivityRepository已补completeCount与randomCount*2；新外部副本局部编译通过，沿用原4项针对性回归OK (4 tests)，Mapper解析/绑定检查通过。破坏副本完成量映射后1项预期失败，恢复与用户文件逐字节一致后再次4项通过。此前4张HTTP截图覆盖正常空列表首页/非法商品ID/结算成功/空支付时间；本次非空团及断点复验仅用户报告完成，未附新截图，未记为代理亲验。完整Maven仍模型依赖解析失败，全包/代理DB集成/并发未运行。用户已提交 cba80c5。 |
| [20 / 3-2 DeepSeek处理UI与接口对接](study/20-3-2-DeepSeek处理UI与接口对接.md) | 学习序号20 | 已通过 | AI实现前端并经ego-browser模拟链路验证；用户提交4e69f5c，另附4张真实联调截图：非空团首页（xfg06团21959544，价格100/10/90，统计4/1/6）、参团锁单0000含orderId与90.00弹窗、结算成功提示、刷新后xfg07看同团completeCount=2、lockCount=2、allTeamUserCount=7，outTradeNo一致。Mermaid引号语法修复并扫描8图通过。真实双库SQL前后对比未单独截图，以响应字段交叉验证；记为真实联调通过，并发/回滚不在此范围 |
| [25 / 3-3 小商城对接营销锁单](study/25-3-3-小商城对接营销锁单.md) | 学习序号25 | 已通过 | 2026-11-06读用户两侧手敲实现，本节金额/HTTP/失败中断/CREATE恢复/PAY_WAIT复用未见必改漏项。项目外263文件哈希副本：商城JDK8离线六模块BUILD SUCCESS（业务测试跳过），拼团Maven受resources插件缓存ID阻塞、141主源码javac通过；13商城+6拼团隔离探针通过，传原价的破坏实验预期失败、哈希恢复后13项重新通过。用户报告14位外部号超过拼团out_trade_no varchar(12)，改新商城生成器12位后成功；在代理询问同单重试/表单金额/双库/失败恢复后明确回复“已经验证过了呀”，据此按用户真实验证确认验收通过，不再重复索要材料。未单独留存其同单截图/日志，不声称代理亲验DB/Redis/支付宝；全量app、并发与事务回滚未验证。原商城只读。2026-11-06续课已核对提交：拼团a59864f、商城bf40698，保留原验收证据边界，不重开3-3。 |
| [26 / 3-4 小商城对接营销结算](study/26-3-4-小商城对接营销结算.md) | 学习序号26 | 已通过 | 2026-11-06读两仓真实改动，确认V2故障的GoodsRepository DAO误调用与批次处理在校验循环内两项已修正，未见本节新必改项。全新外部262文件哈希副本：商城六模块离线BUILD SUCCESS（2测试源码编译，业务测试跳过）；拼团Maven仍插件缓存ID阻塞、141主源码javac通过；12项隔离回归通过。仅副本改回DAO误调用后普通单履约断言预期失败、哈希恢复后12项重过。用户明确确认V1–V5已做，记真实验证用户确认；原V6不做、不记欠账。代理未亲验DB/Redis/支付宝/双服务、未运行全量app/并发/回滚或目标Mermaid渲染，不重复索要截图。历史详情见教程第16节。后续规则整理已实查两仓main，业务提交为拼团a4440bb、商城6d7a0ea；教程尚未跟踪，不把新规则整理误作业务未提交。本会话不开3-5。 |
| [27 / 3-5 小商城UI与接口对接](study/27-3-5-小商城UI与接口对接.md) | 学习序号27 | 已通过 | **最终验收2026-11-08：本地模拟支付范围通过。** 用户在Cookie切换标签内演示身份的指导后明确确认链路打通，记用户实际测试确认，不冒充代理亲验双库；不另索旧截图，不宣称所有负向用例均有独立证据。代理收尾读真实DTO/Controller及MockPayPort、独立MockPaymentController、真实端口与查单Job条件，未见本节阻断项；全新87文件哈希商城副本JDK8父工程+六模块离线BUILD SUCCESS（2测试源码编译，业务测试跳过），11项隔离断言通过；移除副本local隔离后profile断言预期失败，原字节恢复后11项重过；前端node语法与工作区diff检查通过。暂存区两个模拟Java文件仍为初始骨架AM，cached diff检查有旧骨架尾空格，需用户重新暂存完整实现，非当前工作区编译失败。真实支付宝支付仍受外部环境阻塞，全量app/并发/回滚及目标Mermaid未运行。以下为备课和排障历史，待验收措辞按本段最终结论解释： 2026-11-06只读核对原文及两参考仓库3-5分支，明确商城activityId透传与MsgID兼容已存在；AI只改商城docs/dev-ops/nginx/html的index.html、login.html并新增js/index.js、js/login.js，未改两仓后端。教程仅三块，拼团DTO字段和Controller映射由用户手敲。ego-browser任务空间2连接成功；旧页面缺少拼团按钮/真实价格的探针先失败，更新后两轮累计18项浏览器替身检查通过，另2项满团/过期拦截回归通过；375px移动布局未横向溢出。使用本机替身HTTP而非真实服务，扫码成功为模拟响应，表单submit被截获未访问支付平台，不冒充真实登录/支付。后续用户真实测试发现IDEA静态入口`localhost:63342`把相对`/api`请求发到63342导致404；已在商城`login.js`、`index.js`增加入口判断：IDEA跨端口请求商城8080，Nginx 80/443继续走同源`/api`。代理随后以临时HTTP入口+真实双后端复验：二维码请求到8080并显示“二维码已就绪”，首页请求到8091并渲染100/90价格；未执行真实扫码和支付。用户真实页面继续测试发现支付宝返回表单含`type="submit"`控件，前端原校验误判为“支付字段格式异常”导致不跳转；已修复为允许submit控件、只复制hidden签名字段，待用户复验。截图两次Page.captureScreenshot超时，视觉截图未完成。仓库外184+85文件哈希副本：商城JDK8父工程及六模块离线BUILD SUCCESS，2测试源码编译、业务测试跳过；拼团Maven仍resources:2.5缓存来源阻塞，应用教程增量后的141主源码javac通过，6项Controller隔离契约断言通过；仅副本移除activityId映射后契约按预期失败，原字节恢复后6项重过。javac有历史弃用/unchecked与探针宽类路径多SLF4J绑定警告，不等同Maven构建或全量测试。用户后端、真实扫码/沙箱/双库验证及目标Mermaid10.1.0渲染尚未确认；不重开3-3/3-4。 |

| [30 / 2-16 引入RabbitMQ分布式多端消费](study/30-2-16-引入RabbitMQ分布式多端消费.md) | 学习序号30 | 已通过（本节范围） | 用户已手敲并重启两套应用，真实 RabbitMQ 5条消息双队列消费符合预期；代码复审确认 AMQP 版本已与 Boot 2.7.12 对齐、无效 `template.delivery-mode` 已删除。全量 JDK8 Maven 构建受仓库缓存环境阻塞，破坏性实验未运行；不代表全工程构建、消息幂等、失败补偿或生产级可靠投递。 |
| [32 / 2-18 消费MQ结算消息](study/32-2-18-消费MQ结算消息.md) | 学习序号32 | 已通过 | 2026-11-29 验收通过（本节范围，待用户提交）。拼团仓已前置提交 `b18316b`（`model.vo`→`model.bo`、`LockMarketPayOrderRequestDTO.NotifyConfig`）；商城仓由用户手敲完成锁单切 MQ、消费 `topic.team_success` 与商城内部发货 MQ `topic.order_pay_success`。用户确认 V1–V4 真实验证全部完成（并附 V4 脏消息 `99999999` 触发 `AppException` 进入重投的真实控制台日志）。代理逐文件审阅真实源码及 `application-local.yml` 拓扑，仓外副本 JDK 8 离线构建 `mvn -o -DskipTests test-compile package` 通过（59 主源码 + 2 测试源码 `BUILD SUCCESS`）；仓外纯内存 10 项隔离验收测试 `Tests run: 10, Failures: 0`；2 项关键行破坏实验（`OrderServiceImpl` 普通单发 MQ 挪入 `if` 内、`TeamSuccessMessageListener` 吞异常）均按预期失败，SHA256 哈希核对恢复后 `clean test` 10/10 重过。非阻断整理建议：`GroupBuyMarketClient` 保留未使用的 `@Value` `notifyUrl` 字段、`OrderServiceImpl` 成团发 MQ 日志文案及 `fastjson`/`fastjson2` 导入可统一。未验证项：两仓现有 `@SpringBootTest`（涉及真实 MySQL/外部依赖）未执行、代理未直连真实 MySQL/RabbitMQ/支付宝沙箱、死信队列/最大重试次数/多实例并发压测与跨服务事务不在本节通过声明内。 |
| [33 / 2-19 独占锁和无锁化场景运用](study/33-2-19-独占锁和无锁化场景运用.md) | 学习序号33 | 已通过 | 2026-12-09 验收通过并已提交 `1facc9c`（本节范围）。本节起切换为「设计对齐 → AI实现与自验 → 思路走读与真实验收」模式，并以本节作为新版三块式教程样板。已完成代码落盘（`GroupBuyNotifyJob` Redisson 独占锁 + `TradeRepository` Lua 原子预占与 TTL + `RedissonService.evalLong`/`incr` + `TradeServiceImpl` 失败恢复编排，并修复原课程 `setAtomicLong` 导致的基准错位死锁与计数倒退 Bug；核对 `group_buy_order_mapper.xml` 已有 `lock_count < target_count` 兜底；不含参考分支附带的 `MarketNode2CompletableFuture` 重构）。代理仓外副本自验通过：JDK 8 离线构建 `mvn -o -DskipTests test-compile package` 双服务 `BUILD SUCCESS`；针对性隔离测试通过（前置 5/5 + 本轮 JUnit 5 3/3），关键行破坏实验（将 Lua `(current + 2)` 改为 `(current + 1)`）按预期失败（1 failure），逐字节 SHA256 恢复后 `clean test` 3/3 重新通过。真实环境验收通过：用户确认 V1–V3 全部符合预期并完成 2 题设计互动追问（不选 `DECR` 避免撞旧 `SETNX` 占位 key；Redis 重启丢 key 后由 MySQL `lock_count < target_count` 兜底返回 `E0005` 不超卖）；代理经用户授权向本机已启动的双实例（`8091` + `8092`）真实锁单接口并发压发 8 个用户（`xfg02`–`xfg09`）抢占 `teamId=23508174`（`xfg01` 已开团，剩余 2 个名额），实测 2 笔 `0000` 成功（`xfg04`、`xfg08`）+ 6 笔 `E0008` 缓存库存不足拦截，无 500/编解码异常。未验证项：大规模 JMeter/k6 压测数据（用户计划功能收官后统一开展压测并沉淀简历数据）、Redis 主从故障切换脑裂、服务重启后缓存重建与全量 `@SpringBootTest` 不在本节通过声明内。 |
| [34 / 2-20 函数式数据缓存和降级到DB处理](study/34-2-20-函数式数据缓存和降级到DB处理.md) | 学习序号34 | 已通过 | 2026-12-13 验收通过并已提交 `caa801d`（本节范围）。设计对齐后由代理按用户确认的推荐方案落盘：新增组合式 `RedisCacheHelper`（封装 Cache-Aside、`Supplier<T>` 延迟求值、DCC 主动降级、Redis 读/写异常被动兜底 DB 及 `TimeUnit` TTL 支持）；`DCCService` 新增 `@DCCValue("cacheOpenSwitch:0") private volatile String cacheOpenSwitch`（修复原课程 `cacheSwitch` 与字段名不一致导致的 `NoSuchFieldException`）；`GroupBuyActivity`/`GroupBuyDiscount` 补充语义短 Key 并将 `GroupBuyDiscount.discountId` 对齐为 `String`；`ActivityRepository.queryGroupBuyActivityDiscount` 接入 30 分钟 TTL 旁路缓存（不含 `TradeRepository` 锁单强校验路径）。代理仓外副本自验通过：JDK 8 离线构建 `mvn -o -DskipTests test-compile package` 双服务 `BUILD SUCCESS`（`group-buy-service` 81 主源码 + 9 测试源码、`s-pay-mall-service` 59 主源码 + 2 测试源码）；仓外纯内存隔离测试 `RedisCacheHelperAndActivityRepositoryIsolatedTest` 8/8 通过（覆盖缓存命中跳过 `Supplier`、未命中回源并写 30 分钟 TTL、空值不缓存、DCC 注解 Key 与字段名反射一致及主动降级、Redis 读写异常自动降级 DB、DB 异常原样上抛、`ActivityRepository` 完整编排、`JsonJacksonCodec` 往返编解码）；2 项无 BOM 关键行破坏实验均在编译通过后精准触发测试失败（将 `@DCCValue` 改回 `cacheSwitch:0` 报 1 failure；绕过主动降级判定报 2 failures），逐字节恢复后 SHA256 与主仓完全一致，`clean test` 8/8 重过。真实环境验收与设计互动通过：用户明确确认本机 V1–V3 真实验证（冷缓存 30 分钟 TTL 回写、热缓存跳过 DB、DCC 热切 `cacheOpenSwitch=1` 主动降级与恢复）全部符合预期，并完成 2 题设计互动追问（第 1 题独立指出 Redis 宕机时依赖 Redis 的 DCC 开关同样失灵、靠 `RedisCacheHelper` 异常捕获被动降级兜底；第 2 题已结合 SQL 语义串台与 30 分钟下线资损窗口讲透首页试算与锁单校验不共用缓存 Key 的原因）。未验证项：代理未直连用户本机 MySQL/Redis（V1–V3 属用户实测确认）、全量 `@SpringBootTest`、后台配置更新删缓存联动、缓存穿透布隆过滤器及压测数据不在本节通过声明内。 |
| [35 / 2-21 引入扳手工程](study/35-2-21-引入扳手工程.md) | 学习序号35 | 已通过 | 2026-12-14 验收通过并已提交 `a8ce9fe`（本节范围）。设计对齐后用户选定「方案 A + A2」：不引入外部 37 MB 胖包 `xfg-wrench` 与已弃用的 DDD 设计模式框架，在根聚合 `pom.xml` 下新增标准轻量级 Spring Boot Starter 子模块 `common-wrench-starter`（薄 JAR 15.6 KB，自动生成 `spring-configuration-metadata.json`，采用 Spring Boot 2.7 `AutoConfiguration.imports`、`@AutoConfiguration`、`@ConditionalOnClass`/`@ConditionalOnBean`/`@ConditionalOnProperty`/`@ConditionalOnMissingBean`，`static @Bean` + `ObjectProvider<DccConfigManager>` 避免过早实例化，直接复用宿主 `RedissonClient`，结构化 `DccConfigMessage` + `DccConfigPublisher` 解决原逗号截断缺陷，启动期缓存 `(targetObject, Field)` 解除字段名强绑定并支持 `split(":", 2)` 保护含冒号默认值）。`group-buy-service` 引入该模块，删除本地 `DCCValue` 与 `DCCValueBeanFactory`，升级 `DCCService`（全部 4 个字段加 `volatile`）与 `DCCController`，同步将 `MarketServiceImpl` 异步超时由 `500L, TimeUnit.MINUTES` 修正为 `5000L, TimeUnit.MILLISECONDS`，并在 `application.yml` 配置 `sirius.wrench.dcc.system: group-buy-market`。代理仓外副本自验通过：JDK 8 离线构建 `mvn -o -DskipTests test-compile package` 全 4 单元 `BUILD SUCCESS`（`common-wrench-starter` 7 主源码、`group-buy-service` 79 主源码 + 9 测试源码、`s-pay-mall-service` 59 主源码 + 2 测试源码）；纯内存隔离测试 10/10 通过（`DccAutoConfigurationIsolatedTest` 8/8 + `GroupBuyDccStarterIsolatedTest` 2/2）；2 项无 BOM 关键行破坏实验（清空 `AutoConfiguration.imports`、`split(":", 2)` 改回 `split(":")`）均编译通过并精准触发 Surefire 失败，逐字节恢复且 SHA256 与主仓完全一致后 `clean test` 10/10 重过。真实环境验收与设计互动通过：用户明确确认本机 V1–V4（自动装配与新 Redis 命名空间 Key、多值逗号黑名单热更新、降级开关热切换与配置提示/条件装配观察）全部完成，并完成 2 题设计互动追问（准确答出 `AutoConfigurationExcludeFilter` 排除提前扫描与 `static @Bean` 避免过早实例化思路，代理已补强 `repackage` 的 `BOOT-INF/classes` 目录结构与 `ObjectProvider` 避免跳过 `BeanPostProcessor` 细节）。未验证项：代理未直连用户本机 MySQL/Redis（V1–V4 属用户实测确认）、全量 `@SpringBootTest`、动态限流（下节 36/2-22）、私服发布与并发压测不在本节通过声明内。 |
| [36 / 2-22 动态限流配置](study/36-2-22-动态限流配置.md) | 学习序号36 | 已通过 | 2026-12-15 验收通过并已提交 `24079fa`（本节范围）。设计对齐后按用户确认的「方案 1（Spring 原生 Advisor 零 AspectJ）+ 最小业务边界」完成代码落盘与教程交付：`common-wrench-starter` 引入 `guava:32.1.3-jre` 并扩展 `com.sirius.wrench.ratelimiter`（`@RateLimiterAccessInterceptor`、`RateLimiterProperties`、独立普通 Bean `RateLimiterDynamicSwitch` 持有 `@DCCValue("rateLimiterSwitch:open")`、`RateLimiterKeyResolver` 支持 `all`/SpEL/参数名/反射字段缓存、`RateLimiterMethodInterceptor` 实现方法签名隔离 Key + 有界 `expireAfterAccess` 令牌桶 + `AtomicLong` 黑名单 + 降级异常解包、`RateLimiterAutoConfiguration` 以 `@Role(BeanDefinition.ROLE_INFRASTRUCTURE)` 注册原生 `Advisor` 并加入 `AutoConfiguration.imports`，薄 JAR 29.76 KB 且生成全部 8 项配置元数据）；`group-buy-service` 新增 `ResponseCode.RATE_LIMITER("0006", "接口限流")`，`MarketIndexController.queryGroupBuyMarketConfig` 接入限流注解与 `queryGroupBuyMarketConfigFallBack`，`DCCController` 补充调试注释，`application.yml` 显式配置 `sirius.wrench.rate-limiter.enabled: true`。代理仓外副本自验通过：JDK 8 离线构建 `mvn -o -DskipTests test-compile package` 全 4 单元 `BUILD SUCCESS`（`common-wrench-starter` 13 主源码、`group-buy-service` 79 主源码 + 9 测试源码、`s-pay-mall-service` 59 主源码 + 2 测试源码）；纯内存隔离测试 7/7 通过（`RateLimiterAutoConfigurationIsolatedTest` 6/6 + `GroupBuyRateLimiterIsolatedTest` 1/1）；2 项无 BOM 关键行破坏实验均编译通过并精准触发 Surefire 失败（移除 `Advisor` 的 `@Role(ROLE_INFRASTRUCTURE)` 报 5 failures；去掉 `compositeKey` 方法前缀改回仅用 `attrValue` 报 2 failures），逐字节恢复且 SHA256 与主仓完全一致后 `clean test` 7/7 重过。真实环境验收与设计互动通过：用户明确确认本机 V1–V4（启动装配与 Redis Key、连续请求触发令牌桶与 24h 黑名单、用户隔离与 DCC 热切 `close`/`open`、IDEA 走读与配置元数据）全部符合预期，并准确回答 2 题设计互动追问（提前实例化跳过 `DccBeanPostProcessor`、`InfrastructureAdvisorAutoProxyCreator` 过滤非 `ROLE_INFRASTRUCTURE` Advisor、多机扩容单机缓存不共享及分布式限流演进）。未验证项：代理未直连用户本机 MySQL/Redis（V1–V4 属用户实测确认）、全量 `@SpringBootTest`、分布式集群总 QPS 限流（Redis Lua/网关限流）、黑名单跨节点共享与压测数据不在本节通过声明内。 |

### 29 / 3-6 验收收尾（2026-11-08，已通过本节范围）

- 教程：[29 / 3-6 浏览器指纹无痕登录](study/29-3-6-浏览器指纹无痕登录.md)。用户讨论后明确选择指纹只参与二维码场景绑定，仍由微信扫码返回openid；不照搬参考指纹直接写身份Cookie的按钮，不加演示用户切换页面，不改人群名单。控制台切换xfg01等仍只用于本地交易演示，不冒充认证。
- 接手及对照范围已核对：两仓起始均为main且干净；学习顺序调整已提交拼团9bd0434、商城3d83fd2。只读核对29节原文及商城参考分支3-5到`3-6-250223-xfg-s-pay-mall-fingerprintjs`差异；未切分支、未用master后续能力、未改原商城或部署。
- 用户已手敲商城后端7个Java文件的8段增量，并确认真实取码、微信扫码回调、匹配/错误场景、空场景、绑定过期与重新取码验证符合预期。真实微信账号未入人群不影响本节登录验收，不要求重跑三人成团或补旧截图。
- 后端实现为字符串场景二维码、JDK UUID兼容旧取码、独立Guava绑定缓存（1分钟、最大10000）、新接口参数校验与绑定检查；旧扫码回调及旧接口兼容保留。旧查询无场景检查，因此本节只是新页面流程关联，不是强制身份认证。已明确同场景重新取码覆盖旧绑定、进程重启丢失、多实例不共享及指纹可伪造边界。
- AI只修改商城源码login.html、js/login.js并加入本地固定FingerprintJS 4.6.2与原BSL许可；关闭库monitoring，指纹失败不降级旧接口、不把指纹当身份。未改index.js、支付/模拟Controller、私有配置、旧build/static或原商城。
- 代理复核用户当前真实代码：仓外复制86个源码文件后用JDK8离线构建，父工程及六模块BUILD SUCCESS，业务测试明确跳过；16项登录场景契约全部通过，覆盖绑定、错误scene、错误ticket、过期绑定、HTTP响应及扫码结果查询。破坏副本绑定匹配检查后，错误scene用例按预期失败；原字节恢复后16项重新通过。探针不启动Spring应用、不连DB/Redis/微信/支付，不等同全量业务测试。
- 前端此前已由代理用Node契约8/8通过，并用ego-browser实跑真实本地指纹库、32位大写场景请求、ticket编码、未扫码等待不写身份、替身成功跳转及库加载失败不降级；API为替身，不冒充真实扫码。Mermaid 10.1.0流程图渲染通过。
- 本节验收通过范围是“浏览器指纹辅助关联一次微信扫码登录请求”。它不提供可信身份认证，不直接解决三人成团用户切换，也未验证多实例共享、服务重启恢复、全量app测试、并发或事务回滚。3-3至3-5既有通过范围和支付宝真实支付待恢复补验保持不变。

### 3-5模拟支付追加与收尾（2026-11-08）

- 用户明确要求在27节末尾追加模拟支付，原前文不改；已保存原字节并核对追加后原文前缀逐字节不变。后端仍用户手敲：新增MockPayPort、独立MockPaymentController，对AlipayPort/NoPayNotifyOrderJob增加互斥条件，local私有开关启用；原支付宝Controller及验签不动。AI已实现商城现有弹窗的模拟描述/确认分支，非新增App或二维码。
- 仅仓库外抽取本追加7段代码应用累积商城副本，JDK8离线父工程及六模块BUILD SUCCESS，业务测试跳过；11项隔离断言通过（描述金额、token、远程/代理拒绝、确认调用、完成后不重复、PAY_SUCCESS拒绝盲重试、真实订单排除及profile边界）。去掉副本local隔离注解后profile断言按预期失败，逐字节恢复后11项重过。不代表DB/HTTP/浏览器完整联调。当时前端追加未由代理浏览器实跑，后端由用户自行手敲；收尾已读取其真实实现，并用全新副本重建/重跑11项及破坏实验，结果见上方最终验收。
- 支付宝阻塞：用户新订单/另账号仍SYSTEM_ERROR；代理在此前正常的云端原商城授权单次对照中也复现沙箱收银台SYSTEM_ERROR，未付款，未修改原商城。官方4月维护公告与历史反馈不能证明当前全局维护；本轮按外部沙箱支付受阻处理，不继续盲改密钥/网关。用户同意模拟链路通过后按模拟范围验收并继续学习，真实支付宝签名/收银台/支付通知/交易查询保留待恢复补验。用户后续已确认模拟链路打通，3-5按本地模拟范围通过；本会话只收尾，不提前备下一节。

### 当前验证欠账

- 31节代理仓外 JDK8 Maven package 与全量 test 均被 `maven-resources-plugin:2.5` 的离线缓存来源不匹配阻断，未进入编译和测试执行；用户真实 MQ 结算由用户确认。第31节提交 `e7d2428` 已补齐 `group_buy_order.notify_type`、`notify_task.notify_type` 和 `notify_task.notify_mq` 的全量 SQL 快照；后续若重新初始化数据库，以该提交中的脚本为准。
- 3-5本地模拟支付链路已按用户最终确认与代理真实源码/副本检查收尾，不因缺少额外截图重开。**待恢复补验的是支付宝真实收银台付款、平台异步通知验签、支付后结算及交易查询链路**；模拟结果不能替代这些证据。代理此前亲验真实ticket请求8080、首页请求8091及100/90渲染，本轮未亲验用户双库/Redis；全量app/并发/回滚及目标Mermaid10.1.0未运行。ego截图通道曾两次超时，不把代理工具限制转为用户重做旧测试的作业。
- 当前模拟仅在local显式开启且本机直连；切回支付宝要关闭payment.mock.enabled并重启，确认模拟接口404、真实支付端口及查单Job恢复。先完成当前模式旧单，再用无遗留未完成单的用户测另一模式，不清库或把模拟单改成真支付单。私有local开关不随Git迁移，下一环境需私下恢复；新openid若不在标签会被正常拒绝，演示用户Cookie切换仅验证交易，不冒充微信认证。
- 3-5沿用商城同用户同商品未支付单复用语义：切换营销方式会拒绝，参团目标也不能仅凭新按钮认定已改变；前端以返回支付表单金额为准。openid Cookie仍非可信身份认证，表单主机白名单仅服务受控沙箱，不能用于公网生产交易。本轮未动被忽略static/html与build旧页面，不误认页面源已部署或自动同步。

- 3-4已按用户V1–V5真实验证确认及代理当前源码审阅/隔离回归收尾；原V6取消，不作为用户欠账，后续只给必做项。代理12项替身检查不等于双库/支付亲验；用户确认范围与代理未验证范围保留。成团通知地址仍是开团快照，旧团/旧任务不随local改变，不因本节通过误认自动迁移。
- 3-4设计边界：营销结算不是强幂等（已结算再请求可能E0104，不能盲认成功）；本地先记PAY_SUCCESS后远程失败，现有Job只查PAY_WAIT，不包含营销补偿；Guava非持久消息，普通单更新后事件失败/丢失窗口仍在。新成团回调缺认证及订单-团关联核验，仅供本机受控测试，不能公网部署为发货依据；真实履约/并发/跨服务事务不在本节通过声明内。
- 3-3已按用户最终真实验证确认通过，缺少代理独立采集的同单截图/日志只是证据边界，不再作为用户待完成作业。两侧原建表脚本仍不含本节新增金额列，教程提供增量SQL；迁移/重建时必须执行增量，不以本机已加列认定脚本同步。旧14位CREATE不会因新生成器改变，不截断或单边改号。插入异常误包装为INDEX_EXCEPTION属历史缺陷，建议收窄分类并保留原因，未代改；这些记录不自动重开本节验收。
- 2-15 两处代码遗漏已修订并经项目外针对性回归复验通过；非空团真实接口复验由用户报告完成，尚无本次新响应/截图，不将其记为代理已核验的集成证据。
- 本轮在 Maven 安装目录的既有 `mvn-repo` 找到 Redisson 3.26.0，未安装或改配置；已用它补齐ActivityRepository/IRedisService局部源码编译。早先“核心缓存缺失”仅代表当时检查的默认缓存路径，不再作为本轮该类无法验证的理由。
- Maven 离线缓存来源与仓库上下文不匹配，完整构建仍受阻；局部 javac 不能替代 Maven 全工程验证。
- 用户已提供2-13单笔正向SQL前后截图；代理未连接其数据库。后续真实测试仍需独立库和Redis范围；事务回滚、并发通知与成团末笔并发仍未验证。
- 当前锁单 SQL 的 `lock_count > 0` 与参考 2-13 的 `lock_count < target_count` 不同，缺少本条 SQL 的加锁单量上限；本轮仅记录，不代改。
- 结算明细更新缺少旧状态条件、最后成团判断使用事务前团快照的问题，不因新增规则链自动修复。
- 2-14 本轮完整 Maven 在模型依赖解析阶段失败（离线缓存来源不匹配），未自动下载或改配置。当时局部编译未覆盖 TradePort/IRedisService 与 Application；当时检查路径未找到对应 Redisson 核心缓存。后续已找到缓存且3-3本轮直接编译覆盖全部主源码，不再把核心缓存缺失作为当前阻塞；这仍不替代Maven全工程验证。真实 HTTP、Redis 抢锁、调度触发、多实例重复通知和数据库回滚均未运行；锁仅包发送不包状态更新的重复窗口仍存在，不宣称恰好一次或并发下严格最多五次。
- 2-14 可选整理：TradeNotifyLearningTest 使用 JUnit 4 的 Test/Before，却导入 JUnit 5 的 assertEquals，本轮补齐现有依赖可运行，不是必改错误；可统一为 JUnit 4 断言。提交前注意核对 SQL 导出与原脚本删除的暂存状态，避免无意提交本地测试数据。

状态只使用：`未开始` / `编写中` / `待验收` / `已通过`。教程交付后标为待验收；只有完成实际学习验收才能标已通过。

### 当前节收尾记录（36 / 2-22 已通过并已提交）

1. 本节按用户确认的「方案 1（Spring 原生 Advisor 零 AspectJ）+ 最小业务边界」完成 `common-wrench-starter` 动态限流组件扩展、`group-buy-service` 首页接口接入与新版三块式教程 `docs/study/36-2-22-动态限流配置.md` 落盘并提交（`24079fa`）；代理已在仓外副本完成 JDK 8 离线全 4 单元构建、7/7 纯内存隔离测试与 2 项关键行破坏实验恢复重过。
2. 用户已确认本机 V1–V4 真实验证全部符合预期，并准确完成 2 题设计互动追问。
3. 本节已正式收官（同步更新 `AGENTS.md`、`README.md` 与本指南记录 `common-wrench-starter` 原生 AOP 动态限流能力）；下一节为 `37 / 2-23 ELK AI MCP 检索`（参考分支 `2-23-xfg-elk-ai-mcp`）。

## 教学约定（2026-10-23 确认；2026-11-23 补充 MVC 原则；2026-12-09 升级为思路走读与设计对齐模式）

- **协作与教程升级（2026-12-09 确认，第 33 节起生效）**：用户不再手敲业务代码，精力聚焦在业务流程、架构思路、关键代码走读与真实验收。每节遵循「先汇报设计思路 → 用户确认后由代理落盘实现并完成仓外副本构建/隔离测试/破坏实验自验 → 交付新版三块式教程（本节干了什么与知识点 / 关键代码走读 / 真实测试与验收清单）→ 用户走读与真实测试 + 对话中 1~2 题设计互动追问 → 确认提交」；根 `GEMINI.md` 已通过 `@AGENTS.md` 同步引入根规则。
- **架构原则（2026-11-23 确认）**：两仓库均已重构为单模块 Spring Boot MVC。从第 32 节起，后续教程只借鉴原教程的业务内容与每节新增功能点，不再借鉴原 DDD 参考项目的实现写法，统一采用当前 MVC 架构实现。

- **目标**：吃透业务与设计，后续能据实写简历、回答追问；不是直接获取 AI 代写的成品。
- **方式**：以读现有代码为主，卡住的机制再单独练，不重抄整个项目。业务流程、库表、分层、设计模式、并发与事务都结合案例展开；Java、Spring 基础随用随补。
- **环境**：用户确认 MySQL、Redis 可用，日常通过 IDEA 运行。可用不等于已隔离测试数据，运行写库测试前仍需确认库和数据范围。
- **节奏**：先一节合并复习；后续与原文按作者学习序号一一对应。验收通过后的提交与续课门槛见根 `AGENTS.md` 第③节；批改结束先停下，给用户自行提交本节的机会。
- **职责**：后端由用户手敲，AI写教程、审阅与验收，不自行改后端；用户现已授权前端由AI实现并验证，文档只挑关键接口调用、响应与渲染链路简讲，具体边界见根规则。
- **产物**：教程在 `docs/study`；根 `AGENTS.md` 记录跨区域约束，`docs/study/AGENTS.md` 记录教学规格。从27 / 3-5起正文只围绕业务流程与设计原因、手敲步骤、必做真实验证；工作汇报在对话说，验收证据和欠账保留本指南。旧教程保持原样，不为新风格批量回改。
- **教学反馈**：后续按 `docs/study/AGENTS.md` 执行：用户不再手敲纯学习/替身测试，优先真实接口步骤或能长期回归的业务测试；类与接口方法要有职责/口径注释，主动用配白话解释的Mermaid图讲清流程。本轮用户已自行删除旧学习测试，不要求恢复。

## 每节的教学流程

1. **先看业务问题** —— 从一笔具体交易和数据变化出发，不上来罗列抽象接口。
2. **推导设计** —— 直接写会遇到什么问题、如何逐个拆解、引入的模式有什么代价。
3. **对照代码** —— 结合原文、对应章节分支和用户真实实现；明确类、方法与 SQL 的调用关系。
4. **IDEA 跟读与验证** —— 给出断点、输入前提和观察判据；不捏造运行输出，不默认执行会污染现有数据的测试。
5. **自测与验收** —— 先独立回答和定位代码，再对照参考分析；不通过则补当前节，不提前开下一节。

后续教学不再沿用旧草案中“其余留给自读”的限制；讲解深度以用户能解释具体业务与实现为准。

## 常用命令

```bash
# 本节相对上一节改了什么（看参考实现）
cd reference/group-buy-market
git diff <上一节分支> <本节分支> --stat
git diff <上一节分支> <本节分支> -- <关注的路径>

# 不切分支直接读某文件
git show <本节分支>:path/to/File.java

# 自己的实现里找对应类
cd ../..
git log --oneline -5
rg --files group-buy-market-domain/src/main/java/com/sirius | rg <关键字>
```

## 自检清单

- 能说清本节引入的**设计模式**解决了什么变化点（哪些代码原本要改、现在不用改）。
- 能在自己工程里指出**同一职责**的类，并与参考实现对比命名/分层差异。
- 本节代码能跑通对应测试（若参考分支带测试类，先看测试断言什么）。
- 讲不出来时回到原文对应章节，而不是先看代码。

## 注意

- 分支名里的日期是作者提交日期，不代表课程先后；顺序看学习序号。
- 3-3 之后主战场在 `reference/s-pay-mall-ddd-market`，两库要切到同一节的分支。
- 自己的包名是 `com.sirius`，参考是 `cn.bugstack`，diff 时别被包名干扰。
