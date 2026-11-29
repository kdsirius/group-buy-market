package com.sirius.test.service.order;

import com.sirius.service.order.IOrderService;
import com.alibaba.fastjson.JSON;
import com.sirius.model.PayOrderResult;
import com.sirius.model.ShopCart;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import javax.annotation.Resource;

/**
 * 使用真实本地 MySQL 验证下单落库，不使用 mock 数据库。
 */
@Slf4j
@SpringBootTest
public class OrderServiceTest {
    @Resource
    private IOrderService orderService;

    @Test
    public void testCreateOrder() throws Exception {
        ShopCart cart = ShopCart.builder()
                .userId("lesson-user")
                .productId("10001")
                .build();

        PayOrderResult result = orderService.createOrder(cart);
        log.info("请求参数:{}", JSON.toJSONString(cart));
        log.info("测试结果:{}", JSON.toJSONString(result));
    }
}
