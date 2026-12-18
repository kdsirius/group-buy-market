package com.sirius.test.service.trade;

import com.alibaba.fastjson.JSON;
import com.sirius.model.bo.TradeRefundBO;
import com.sirius.model.bo.TradeRefundResultBO;
import com.sirius.service.trade.ITradeRefundService;
import lombok.extern.slf4j.Slf4j;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit4.SpringRunner;

import javax.annotation.Resource;

/**
 * 拼团交易逆向退单服务测试（IDEA 真实环境单方法 Debug 验证用）。
 * 执行前请确认使用独立测试数据，并将 userId / outTradeNo 替换为本次新锁定的未支付测试单。
 */
@Slf4j
@RunWith(SpringRunner.class)
@SpringBootTest
public class TradeRefundServiceTest {

    @Resource
    private ITradeRefundService tradeRefundService;

    @Test
    public void test_refundOrder() throws Exception {
        TradeRefundBO refund = TradeRefundBO.builder()
                .userId("xfg01")
                .outTradeNo("909000098121")
                .source("s01")
                .channel("c01")
                .build();

        TradeRefundResultBO result = tradeRefundService.refundOrder(refund);

        log.info("请求参数:{}", JSON.toJSONString(refund));
        log.info("测试结果:{}", JSON.toJSONString(result));
    }

}
