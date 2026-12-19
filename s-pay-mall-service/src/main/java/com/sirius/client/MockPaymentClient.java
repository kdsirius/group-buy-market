package com.sirius.client;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * 本地 Mock 支付客户端实现：当 alipay.mode=mock 时激活，无需支付宝沙箱即可完整联调下单与退款闭环。
 */
@Slf4j
@Service("mockPaymentClient")
@ConditionalOnProperty(prefix = "alipay", name = "mode", havingValue = "mock")
public class MockPaymentClient implements IPaymentClient {

    @Override
    public String doPrepayOrder(String productName, String orderId, BigDecimal totalAmount) {
        if (StringUtils.isAnyBlank(productName, orderId)
                || totalAmount == null || totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Mock预下单参数非法：商品名、订单号不能为空且金额必须大于0");
        }
        String amount = totalAmount.toPlainString();
        log.info("[MOCK支付] 本地模拟预下单成功 orderId={} productName={} amount={}", orderId, productName, amount);
        return "<div class=\"mock-pay-form\" data-order-id=\"" + orderId
                + "\" data-amount=\"" + amount + "\">MOCK_PAY_ORDER:" + orderId + "</div>";
    }

    @Override
    public boolean doRefundOrder(String orderId, BigDecimal refundAmount, String refundReason) {
        if (StringUtils.isBlank(orderId) || refundAmount == null || refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Mock退款参数非法：订单号不能为空且退款金额必须大于0");
        }
        log.info("[MOCK支付] 本地模拟退款成功 orderId={} amount={} reason={}",
                orderId, refundAmount.toPlainString(), StringUtils.isBlank(refundReason) ? "交易退单" : refundReason);
        return true;
    }

}
