package com.sirius.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 支付宝沙箱配置项，与 yml 的 alipay.* 一一对应。 */
@Data
@ConfigurationProperties(prefix = "alipay", ignoreInvalidFields = true)
public class AliPayConfigProperties {
    /** 沙箱应用 APPID（9021 开头） */
    private String app_id;
    /** 商户私钥（PKCS8，自己生成，绝密） */
    private String merchant_private_key;
    /** 支付宝公钥（沙箱页面提供，用于验回调） */
    private String alipay_public_key;
    /** 服务器异步通知：支付宝 POST 过来 */
    private String notify_url;
    /** 页面跳转同步通知：浏览器付完跳回来 */
    private String return_url;
    /** 沙箱网关地址（以沙箱页面显示为准） */
    private String gatewayUrl;
    /** 签名方式 */
    private String sign_type = "RSA2";
    /** 字符编码 */
    private String charset = "utf-8";
    /** 传输格式 */
    private String format = "json";
}
