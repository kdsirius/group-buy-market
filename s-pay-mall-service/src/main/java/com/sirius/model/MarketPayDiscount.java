package com.sirius.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 外部营销锁单成功后形成的金额快照；不包含 HTTP 客户端对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MarketPayDiscount {
    private BigDecimal originalPrice;
    private BigDecimal deductionPrice;
    private BigDecimal payPrice;
}
