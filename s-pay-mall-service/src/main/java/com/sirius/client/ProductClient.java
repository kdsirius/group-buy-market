package com.sirius.client;

import com.sirius.model.Product;
import com.sirius.model.dto.response.ProductDTO;
import org.springframework.stereotype.Component;

/**
 * 商品查询客户端实现：将外部商品 DTO 转换为商城业务模型。
 */
@Component
public class ProductClient implements IProductClient {

    private final MockProductClient mockProductClient;

    public ProductClient(MockProductClient mockProductClient) {
        this.mockProductClient = mockProductClient;
    }

    @Override
    public Product queryProductByProductId(String productId) {
        ProductDTO dto = mockProductClient.queryProductByProductId(productId);
        return Product.builder()
                .productId(dto.getProductId())
                .productName(dto.getProductName())
                .productDesc(dto.getProductDesc())
                .price(dto.getPrice())
                .build();
    }

}
