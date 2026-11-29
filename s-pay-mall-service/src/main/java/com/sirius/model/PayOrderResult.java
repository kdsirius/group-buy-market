package com.sirius.model;

import com.sirius.model.enums.OrderStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** 下单用例返回值：先返回订单号 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PayOrderResult {
    private String userId;
    private String orderId;
    private String payUrl;
    private OrderStatus orderStatus;
    private Integer marketType;
    private BigDecimal marketDeductionAmount;
    private BigDecimal payAmount;
}
