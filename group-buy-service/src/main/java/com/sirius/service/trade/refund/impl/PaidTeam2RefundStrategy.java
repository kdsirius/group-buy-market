package com.sirius.service.trade.refund.impl;

import com.alibaba.fastjson.JSON;
import com.sirius.common.enums.GroupBuyOrderStatus;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import com.sirius.model.bo.GroupBuyTeamBO;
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
 * 已支付、已成团退单策略：订单明细 status 1 → 2，拼团组队 lock_count - 1、complete_count - 1，
 * 非末笔退单将团置为 COMPLETE_FAIL(3)，末笔退单（completeCount == 1）将团置为 fail(2)；
 * 同事务写入退单 MQ 通知任务，并在事务提交后异步即时派发（失败由 GroupBuyNotifyJob 兜底补偿）。
 */
@Slf4j
@Service("paidTeam2RefundStrategy")
public class PaidTeam2RefundStrategy implements IRefundOrderStrategy {

    @Resource
    private TradeRepository tradeRepository;

    @Resource
    private ITradeTaskService tradeTaskService;

    @Resource
    private ThreadPoolExecutor threadPoolExecutor;

    @Override
    public void refundOrder(TradeRefundOrderBO refundOrder) {
        log.info("退单；已支付，已成团 userId:{} teamId:{} orderId:{}",
                refundOrder.getUserId(), refundOrder.getTeamId(), refundOrder.getOrderId());

        GroupBuyTeamBO team = tradeRepository.queryGroupBuyTeamByTeamId(refundOrder.getTeamId());
        if (team == null || team.getCompleteCount() == null) {
            log.warn("退单；已支付，已成团未查询到有效拼团记录 userId:{} teamId:{} orderId:{}",
                    refundOrder.getUserId(), refundOrder.getTeamId(), refundOrder.getOrderId());
            throw new AppException(ResponseCode.E0104);
        }

        // 最后一笔已支付成员退单则整团转失败(2)，否则转完成-含退单(3)
        GroupBuyOrderStatus targetTeamStatus = Integer.valueOf(1).equals(team.getCompleteCount())
                ? GroupBuyOrderStatus.fail
                : GroupBuyOrderStatus.COMPLETE_FAIL;

        // 1. 同一本地事务完成明细/团表更新与本地消息表写入
        NotifyTaskBO notifyTask = tradeRepository.paidTeam2Refund(refundOrder, -1, -1, targetTeamStatus);

        // 2. 事务已提交，异步触发即时 MQ 推送；异常不回抛，由定时任务补偿保障最终一致
        if (notifyTask != null) {
            threadPoolExecutor.execute(() -> {
                Map<String, Integer> notifyResultMap = null;
                try {
                    notifyResultMap = tradeTaskService.execNotifyJob(notifyTask);
                    log.info("回调通知交易退单(已支付，已成团) result:{}", JSON.toJSONString(notifyResultMap));
                } catch (Exception e) {
                    log.error("回调通知交易退单失败(已支付，已成团) teamId:{} orderId:{} result:{}",
                            refundOrder.getTeamId(), refundOrder.getOrderId(),
                            JSON.toJSONString(notifyResultMap), e);
                }
            });
        }
    }

    @Override
    public void reverseStock(TeamRefundSuccessBO teamRefundSuccess) {
        log.info("退单；已支付、已成团，队伍组队结束，不需要恢复锁单量 userId:{} activityId:{} teamId:{} orderId:{}",
                teamRefundSuccess.getUserId(), teamRefundSuccess.getActivityId(),
                teamRefundSuccess.getTeamId(), teamRefundSuccess.getOrderId());
    }

}
