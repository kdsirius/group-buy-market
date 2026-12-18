package com.sirius.client;

import com.sirius.model.dto.response.ProductDTO;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 本地商品数据占位实现：本项目暂不接真实商品服务，固定返回测试商品。
 */
@Component
public class MockProductClient {

    public ProductDTO queryProductByProductId(String productId) {
        ProductDTO product = new ProductDTO();
        product.setProductId(productId);
        product.setProductName("MyBatisBook");
        product.setProductDesc("拼团对接演示商品");
        product.setPrice(new BigDecimal("100.00"));
        return product;
    }

}
