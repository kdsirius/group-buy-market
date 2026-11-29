package com.sirius.client;

import com.alibaba.fastjson.JSONObject;
import com.alipay.api.request.AlipayTradePagePayRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.math.BigDecimal;

/**
 * 支付宝支付客户端实现：封装预下单请求组装与签名调用。
 */
@Service("alipayPaymentClient")
public class AlipayClient implements IPaymentClient {

    @Value("${alipay.notify_url}")
    private String notifyUrl;

    @Value("${alipay.return_url}")
    private String returnUrl;

    @Resource(name = "alipayClient")
    private com.alipay.api.AlipayClient alipaySdkClient;

    @Override
    public String doPrepayOrder(String productName, String orderId, BigDecimal totalAmount) throws Exception {
        // 1. 组装预下单请求：回调地址 + 业务参数（金额转字符串，避免科学计数法）
        AlipayTradePagePayRequest request = new AlipayTradePagePayRequest();
        request.setNotifyUrl(notifyUrl);
        request.setReturnUrl(returnUrl);

        JSONObject bizContent = new JSONObject();
        bizContent.put("out_trade_no", orderId);
        bizContent.put("total_amount", totalAmount.toString());
        bizContent.put("subject", productName);
        bizContent.put("product_code", "FAST_INSTANT_TRADE_PAY");
        request.setBizContent(bizContent.toString());

        // 2. 用商户私钥签名并发起请求，响应是一段自动提交的 form HTML
        return alipaySdkClient.pageExecute(request).getBody();
    }

}
