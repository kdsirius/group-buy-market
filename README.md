# 团购营销交易系统（Group Buy Market）

## 项目介绍

面向电商拼团场景的分布式双服务交易系统，本仓库以 Monorepo 形式统一管理两个独立 Spring Boot MVC 服务：

- **`group-buy-service`（拼团营销服务，启动类 `GroupBuyApplication`，端口 `8091`）**：提供优惠试算、人群标签与规则树过滤、开团/参团锁单、支付后成团结算以及成团回调通知（支持 HTTP 与 RabbitMQ）。
- **`s-pay-mall-service`（商城支付对接服务，启动类 `SPayMallApplication`，端口 `8080`）**：提供微信扫码登录、普通下单与拼团下单（调用拼团锁单）、支付宝沙箱支付与回调结算、消费拼团成团 MQ 以及内部发货 MQ 异步履约。

## 仓库结构

```text
group-buy-market/
├── pom.xml                           # 根聚合 POM（IDEA 打开根目录即可同时导入双服务）
├── group-buy-service/                # 拼团营销服务（Spring Boot 2.7.12 + JDK 8）
├── s-pay-mall-service/               # 商城支付对接服务（Spring Boot 2.7.12 + JDK 8）
└── docs/
    ├── dev-ops/
    │   ├── nginx/
    │   │   ├── group-buy/            # 拼团演示前端
    │   │   └── s-pay-mall/           # 商城前端页面与 Nginx 配置
    │   ├── mysql/sql/                # 数据库初始化 SQL
    │   └── docker-compose-*.yml      # 基础中间件编排
    ├── natapp/                       # 本地内网穿透脱敏配置模板与说明
    └── study/                        # 章节学习笔记
```

## 业务全流程

![拼团业务全流程，优惠试算、开团或参团、锁单、支付、结算与成团通知](docs/assets/business-flow.png)

- **试算与锁单**：规则树校验活动与人群资格，按优惠策略完成试算。锁单保存原价、优惠额和实付金额，同一用户以同一外部交易号重试时复用已有未支付单。
- **结算与异步履约**：商城支付成功后调用拼团结算，拼团在同一个 MySQL 事务内更新订单明细与团完成数，满员时写入通知任务并发送 RabbitMQ 成团消息；商城消费成团消息推进至 `MARKET`，再经商城内部发货 MQ 异步完成履约推进 `DEAL_DONE`。

## 项目技术栈

![项目技术栈。服务端使用 Java 8、Spring Boot 2.7 和 Maven；数据存储使用 MySQL 和 MyBatis；缓存与消息使用 Redis、Redisson、RabbitMQ 和 Spring AMQP；演示页面使用 HTML、CSS 和 JavaScript](docs/assets/tech-stack.png)

## 本地启动指南

1. **准备基础环境**
   - 安装 JDK 8 和 Maven（确保 `JAVA_HOME` 指向 JDK 8），启动本地 MySQL、Redis 与 RabbitMQ。
   - 初始化拼团数据库 `group_buy_market`：[docs/dev-ops/mysql/sql/group_buy_market.sql](docs/dev-ops/mysql/sql/group_buy_market.sql)
   - 初始化商城数据库 `s-pay-mall-market`：[s-pay-mall-service/src/main/resources/sql/s-pay-mall-market.sql](s-pay-mall-service/src/main/resources/sql/s-pay-mall-market.sql)

2. **准备本地配置文件（两服务统一默认 `local` 环境，真实配置已被 `.gitignore` 忽略）**
   - 拼团服务：复制 `group-buy-service/src/main/resources/application-local-template.yml` 为 `application-local.yml`，填写本机 MySQL、Redis 与 RabbitMQ 连接参数。
   - 商城服务：复制 `s-pay-mall-service/src/main/resources/application-local-template.yml` 为 `application-local.yml`，填写本机 MySQL、RabbitMQ、微信测试号与支付宝沙箱配置。
   - 内网穿透（联调微信/支付宝异步回调时需要）：参考 [docs/natapp/README.md](docs/natapp/README.md)，复制 `docs/natapp/config.ini.example` 为 `config.ini` 并填入自己的 `authtoken`。

3. **构建与启动**
   - 在 IDEA 中直接打开仓库根目录 `group-buy-market`，自动识别两个 Maven 模块，分别运行 `com.sirius.GroupBuyApplication`（8091）与 `com.sirius.SPayMallApplication`（8080）。
   - 或在仓库根目录一次性打包双服务：

   ```bash
   mvn -DskipTests package
   ```

4. **打开前端页面**
   - 拼团演示页：[docs/dev-ops/nginx/group-buy/html/login.html](docs/dev-ops/nginx/group-buy/html/login.html)
   - 商城前端页：[docs/dev-ops/nginx/s-pay-mall/html/login.html](docs/dev-ops/nginx/s-pay-mall/html/login.html)
