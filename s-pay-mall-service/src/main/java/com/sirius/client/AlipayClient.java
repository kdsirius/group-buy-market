package com.sirius.client;

import com.alibaba.fastjson.JSONObject;
import com.alipay.api.domain.AlipayTradeRefundModel;
import com.alipay.api.request.AlipayTradePagePayRequest;
import com.alipay.api.request.AlipayTradeRefundRequest;
import com.alipay.api.response.AlipayTradeRefundResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.math.BigDecimal;

/**
 * 支付宝支付客户端实现：封装沙箱预下单与原路退款（默认模式，alipay.mode=alipay 或未配置时生效）。
 */
@Slf4j
@Service("alipayPaymentClient")
@ConditionalOnProperty(prefix = "alipay", name = "mode", havingValue = "alipay", matchIfMissing = true)
public class AlipayClient implements IPaymentClient {

    @Value("${alipay.notify_url}")
    private String notifyUrl;

    @Value("${alipay.return_url}")
    private String returnUrl;

    @Resource(name = "alipayClient")
    private com.alipay.api.AlipayClient alipaySdkClient;

    @Override
    public String doPrepayOrder(String productName, String orderId, BigDecimal totalAmount) throws Exception {
        // 1. 组装预下单请求：回调地址 + 业务参数（金额转 plainString，避免科学计数法）
        AlipayTradePagePayRequest request = new AlipayTradePagePayRequest();
        request.setNotifyUrl(notifyUrl);
        request.setReturnUrl(returnUrl);

        JSONObject bizContent = new JSONObject();
        bizContent.put("out_trade_no", orderId);
        bizContent.put("total_amount", totalAmount.toPlainString());
        bizContent.put("subject", productName);
        bizContent.put("product_code", "FAST_INSTANT_TRADE_PAY");
        request.setBizContent(bizContent.toString());

        // 2. 用商户私钥签名并发起请求，响应是一段自动提交的 form HTML
        return alipaySdkClient.pageExecute(request).getBody();
    }

    @Override
    public boolean doRefundOrder(String orderId, BigDecimal refundAmount, String refundReason) throws Exception {
        if (StringUtils.isBlank(orderId) || refundAmount == null || refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("支付宝退款参数非法：订单号不能为空且退款金额必须大于0");
        }

        AlipayTradeRefundRequest request = new AlipayTradeRefundRequest();
        AlipayTradeRefundModel refundModel = new AlipayTradeRefundModel();
        refundModel.setOutTradeNo(orderId);
        refundModel.setRefundAmount(refundAmount.toPlainString());
        refundModel.setRefundReason(StringUtils.isBlank(refundReason) ? "交易退单" : refundReason);
        request.setBizModel(refundModel);

        AlipayTradeRefundResponse response = alipaySdkClient.execute(request);
        if (response == null) {
            log.error("支付宝退款返回空响应 orderId={} amount={}", orderId, refundAmount.toPlainString());
            return false;
        }
        if (response.isSuccess()) {
            log.info("支付宝退款成功 orderId={} amount={} fundChange={}",
                    orderId, refundAmount.toPlainString(), response.getFundChange());
            return true;
        }
        log.error("支付宝退款失败 orderId={} amount={} code={} msg={} subCode={} subMsg={}",
                orderId, refundAmount.toPlainString(), response.getCode(), response.getMsg(),
                response.getSubCode(), response.getSubMsg());
        return false;
    }

}
