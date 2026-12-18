# Natapp 本地内网穿透使用说明

本地联调微信测试号与支付宝沙箱异步回调时，需要将本机 `8080` 端口映射到公网域名。

## 快速使用

1. 前往 [Natapp 官网](https://natapp.cn/) 下载对应操作系统的可执行文件（如 Windows 为 `natapp.exe`），放到本目录 `docs/natapp/` 下。
2. 在官网创建一条指向 `127.0.0.1:8080` 的 Web 隧道，获取 `authtoken`。
3. 复制本目录下的 `config.ini.example` 为 `config.ini`，填入真实的 `authtoken`。
4. 在本目录运行 `./natapp.exe`（macOS/Linux 运行 `./natapp`），并将分配的公网地址填入 `s-pay-mall-service/src/main/resources/application-local.yml` 中的 `alipay.notify_url` 与微信测试号接口配置。

> 安全提示：`docs/natapp/config.ini` 与 `natapp` 可执行文件均已在根目录 `.gitignore` 中排除，不会被提交到 Git。
