package com.sirius.client;

import java.math.BigDecimal;

/**
 * 支付客户端接口
 */
public interface IPaymentClient {

    String doPrepayOrder(String productName, String orderId, BigDecimal totalAmount) throws Exception;

}
