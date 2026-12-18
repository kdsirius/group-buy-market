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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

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

    /**
     * 41 / 2-27 已支付未成团退单验证：执行前将 userId / outTradeNo 替换为已支付(status=1)且所在团未成团(status=0)的测试单。
     * 等待最多 5 秒观察异步 MQ 推送与 RefundSuccessMessageListener 消费日志。
     */
    @Test
    public void test_paidUnformedRefundOrder() throws Exception {
        TradeRefundBO refund = TradeRefundBO.builder()
                .userId("xfg01")
                .outTradeNo("909000098121")
                .source("s01")
                .channel("c01")
                .build();

        TradeRefundResultBO result = tradeRefundService.refundOrder(refund);

        log.info("请求参数:{}", JSON.toJSONString(refund));
        log.info("测试结果:{}", JSON.toJSONString(result));

        new CountDownLatch(1).await(5, TimeUnit.SECONDS);
    }

    /**
     * 42 / 2-28 已支付已成团退单验证：依次对同一已成团拼团的各笔已支付单执行退单（每次替换 userId / outTradeNo），
     * 观察非末笔退单团状态变为 3(COMPLETE_FAIL)、末笔退单团状态变为 2(fail)，以及 notify_task 生成独立 uuid 并推送 MQ。
     */
    @Test
    public void test_paidFormedRefundOrder() throws Exception {
        TradeRefundBO refund = TradeRefundBO.builder()
                .userId("xfg03")
                .outTradeNo("909000098123")
                .source("s01")
                .channel("c01")
                .build();

        TradeRefundResultBO result = tradeRefundService.refundOrder(refund);

        log.info("请求参数:{}", JSON.toJSONString(refund));
        log.info("测试结果:{}", JSON.toJSONString(result));

        new CountDownLatch(1).await(5, TimeUnit.SECONDS);
    }

}
