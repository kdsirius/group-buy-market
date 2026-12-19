package com.sirius.service.trade.refund.impl;

import com.alibaba.fastjson.JSON;
import com.sirius.model.bo.NotifyTaskBO;
import com.sirius.model.bo.TeamRefundSuccessBO;
import com.sirius.model.bo.TradeRefundOrderBO;
import com.sirius.repository.TradeRepository;
import com.sirius.service.trade.ITradeTaskService;
import com.sirius.service.trade.refund.IRefundOrderStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 已支付、未成团退单策略：订单明细 status 1 → 2，拼团组队 lock_count - 1、complete_count - 1，
 * 同事务写入退单 MQ 通知任务，并在事务提交后异步即时派发（失败由 GroupBuyNotifyJob 兜底补偿）。
 */
@Slf4j
@Service("paid2RefundStrategy")
public class Paid2RefundStrategy implements IRefundOrderStrategy {

    @Resource
    private TradeRepository tradeRepository;

    @Resource
    private ITradeTaskService tradeTaskService;

    @Resource
    private ThreadPoolExecutor threadPoolExecutor;

    @Override
    public void refundOrder(TradeRefundOrderBO refundOrder) {
        log.info("退单；已支付，未成团 userId:{} teamId:{} orderId:{}",
                refundOrder.getUserId(), refundOrder.getTeamId(), refundOrder.getOrderId());

        // 1. 同一本地事务完成明细/团表扣减与本地消息表写入
        NotifyTaskBO notifyTask = tradeRepository.paid2Refund(refundOrder, -1, -1);

        // 2. 事务已提交，异步触发即时 MQ 推送；异常不回抛，由定时任务补偿保障最终一致
        if (notifyTask != null) {
            threadPoolExecutor.execute(() -> {
                Map<String, Integer> notifyResultMap = null;
                try {
                    notifyResultMap = tradeTaskService.execNotifyJob(notifyTask);
                    log.info("回调通知交易退单(已支付，未成团) result:{}", JSON.toJSONString(notifyResultMap));
                } catch (Exception e) {
                    log.error("回调通知交易退单失败(已支付，未成团) teamId:{} orderId:{} result:{}",
                            refundOrder.getTeamId(), refundOrder.getOrderId(),
                            JSON.toJSONString(notifyResultMap), e);
                }
            });
        }
    }

    @Override
    public void reverseStock(TeamRefundSuccessBO teamRefundSuccess) {
        log.info("退单；恢复锁单量 - 已支付，未成团，恢复锁单库存 userId:{} activityId:{} teamId:{} orderId:{}",
                teamRefundSuccess.getUserId(), teamRefundSuccess.getActivityId(),
                teamRefundSuccess.getTeamId(), teamRefundSuccess.getOrderId());
        String recoveryTeamStockKey = TradeRepository.generateRecoveryTeamStockKey(
                teamRefundSuccess.getActivityId(), teamRefundSuccess.getTeamId());
        tradeRepository.refund2AddRecovery(recoveryTeamStockKey, teamRefundSuccess.getOrderId());
    }

}
