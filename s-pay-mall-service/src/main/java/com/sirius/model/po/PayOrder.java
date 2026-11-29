package com.sirius.model.po;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Date;

/**
 * pay_order 表的持久化对象，只服务 MyBatis。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PayOrder {
    private Long id;
    private String userId;
    private String productId;
    private String productName;
    private String orderId;
    private Date orderTime;
    private BigDecimal totalAmount;
    private String status;
    private Integer marketType;
    private BigDecimal marketDeductionAmount;
    private BigDecimal payAmount;
    private String payUrl;
    private Date payTime;
    private Date createTime;
    private Date updateTime;
}
