package com.sirius.model.dto.response;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 外部商品系统返回的数据结构。
 */
@Data
public class ProductDTO {
    private String productId;
    private String productName;
    private String productDesc;
    private BigDecimal price;
}
