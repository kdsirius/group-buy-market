package com.sirius.client;

import java.math.BigDecimal;

/**
 * 支付客户端接口：统一收敛预下单与退款能力，屏蔽支付宝沙箱与本地 Mock 模式差异。
 */
public interface IPaymentClient {

    String doPrepayOrder(String productName, String orderId, BigDecimal totalAmount) throws Exception;

    /**
     * 发起交易退款（按商城订单号原路全额退回）。
     *
     * @param orderId      商城订单号（out_trade_no）
     * @param refundAmount 退款金额（须大于 0）
     * @param refundReason 退款原因
     * @return true 表示渠道明确受理退款成功，false 表示渠道返回业务失败
     */
    boolean doRefundOrder(String orderId, BigDecimal refundAmount, String refundReason) throws Exception;

}
