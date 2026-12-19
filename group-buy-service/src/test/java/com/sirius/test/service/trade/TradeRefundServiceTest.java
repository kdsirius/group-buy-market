package com.sirius.test.service.trade;

import com.alibaba.fastjson.JSON;
import com.sirius.model.bo.TradeRefundBO;
import com.sirius.model.bo.TradeRefundResultBO;
import com.sirius.model.bo.UserGroupBuyOrderDetailBO;
import com.sirius.model.dto.request.LockMarketPayOrderRequestDTO;
import com.sirius.model.dto.response.LockMarketPayOrderResponseDTO;
import com.sirius.service.trade.ITradeRefundService;
import com.sirius.service.trade.ITradeService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.RandomStringUtils;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit4.SpringRunner;

import javax.annotation.Resource;
import java.util.List;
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

    @Resource
    private ITradeService tradeService;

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

    /**
     * 43 / 2-29 联调步骤 1：连续锁满 3 人拼团（自动沿用首笔返回的 teamId），记录日志中的 teamId 与第 3 笔 userId / outTradeNo。
     */
    @Test
    public void test_reverseStock_step1_lockFullTeam() throws Exception {
        String teamId = null;
        String userPrefix = "xfg0";
        for (int i = 1; i <= 3; i++) {
            LockMarketPayOrderRequestDTO req = new LockMarketPayOrderRequestDTO();
            req.setUserId(userPrefix + i);
            req.setTeamId(teamId);
            req.setActivityId(100123L);
            req.setGoodsId("9890001");
            req.setSource("s01");
            req.setChannel("c01");
            req.setOutTradeNo(RandomStringUtils.randomNumeric(12));
            req.setNotifyConfig(LockMarketPayOrderRequestDTO.NotifyConfig.builder()
                    .notifyType("MQ")
                    .build());

            LockMarketPayOrderResponseDTO resp = tradeService.lockMarketPayOrder(req);
            teamId = resp.getTeamId();
            log.info("第{}笔锁单完成 req:{} res:{}", i, JSON.toJSONString(req), JSON.toJSONString(resp));
        }
    }

    /**
     * 43 / 2-29 联调步骤 2：将步骤 1 的第 3 笔 userId / outTradeNo 填入此处执行未支付退单，
     * 等待 MQ 消费并观察 Redis group_buy_market_team_stock_{activityId}_{teamId}_recovery 递增及防重锁写入。
     */
    @Test
    public void test_reverseStock_step2_refundAndWaitMqRecovery() throws Exception {
        TradeRefundBO refund = TradeRefundBO.builder()
                .userId("xfg03")
                .outTradeNo("843080927216")
                .source("s01")
                .channel("c01")
                .build();

        TradeRefundResultBO result = tradeRefundService.refundOrder(refund);
        log.info("退单请求:{} 结果:{}", JSON.toJSONString(refund), JSON.toJSONString(result));

        // 阻塞等待异步 MQ 消费（方便单步调试消费者线程，验收完成后在 IDEA 手动停止即可）
        new CountDownLatch(1).await(5, TimeUnit.MINUTES);
    }

    /**
     * 43 / 2-29 联调步骤 3：将步骤 1 的 teamId 填入此处，验证第 4 位用户可成功补位锁单（第 5 位则会被 E0008 拒绝）。
     */
    @Test
    public void test_reverseStock_step3_lockRecoveredSlot() throws Exception {
        LockMarketPayOrderRequestDTO req = new LockMarketPayOrderRequestDTO();
        req.setUserId("xfg05");
        req.setTeamId("59419858");
        req.setActivityId(100123L);
        req.setGoodsId("9890001");
        req.setSource("s01");
        req.setChannel("c01");
        req.setOutTradeNo(RandomStringUtils.randomNumeric(12));
        req.setNotifyConfig(LockMarketPayOrderRequestDTO.NotifyConfig.builder()
                .notifyType("MQ")
                .build());

        LockMarketPayOrderResponseDTO resp = tradeService.lockMarketPayOrder(req);
        log.info("补位锁单 req:{} res:{}", JSON.toJSONString(req), JSON.toJSONString(resp));
    }

    /**
     * 45 / 2-31 超时未支付扫描联调：将测试团 group_buy_order.valid_end_time 调至当前时间之前，
     * 运行本方法验证自动扫出该未支付锁单、完成退单并写入含 outTradeNo 的退单 MQ 任务。
     */
    @Test
    public void test_queryTimeoutUnpaidOrderList2Refund() throws Exception {
        List<UserGroupBuyOrderDetailBO> timeoutOrderList = tradeRefundService.queryTimeoutUnpaidOrderList();
        log.info("扫描超时未支付订单数量:{}", timeoutOrderList == null ? 0 : timeoutOrderList.size());
        if (timeoutOrderList != null) {
            for (UserGroupBuyOrderDetailBO detail : timeoutOrderList) {
                log.info("命中超时订单 userId:{} teamId:{} activityId:{} outTradeNo:{} validEndTime:{}",
                        detail.getUserId(), detail.getTeamId(), detail.getActivityId(),
                        detail.getOutTradeNo(), detail.getValidEndTime());
                TradeRefundBO refund = TradeRefundBO.builder()
                        .userId(detail.getUserId())
                        .outTradeNo(detail.getOutTradeNo())
                        .source(detail.getSource())
                        .channel(detail.getChannel())
                        .build();
                TradeRefundResultBO result = tradeRefundService.refundOrder(refund);
                log.info("超时自动退单结果:{}", JSON.toJSONString(result));
            }
        }
        new CountDownLatch(1).await(5, TimeUnit.SECONDS);
    }

}
