package com.sirius.model.dto.response;

import lombok.Data;

import java.math.BigDecimal;

/** 拼团响应数据；orderId 是营销单号，不能覆盖本地订单号。 */
@Data
public class LockMarketPayOrderResponseDTO {
    private String orderId;
    private BigDecimal originalPrice;
    private BigDecimal deductionPrice;
    private BigDecimal payPrice;
    private Integer tradeOrderStatus;
}
