package com.sirius.service.trade.refund.impl;

import com.sirius.common.enums.GroupBuyOrderStatus;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import com.sirius.model.bo.GroupBuyTeamBO;
import com.sirius.model.bo.NotifyTaskBO;
import com.sirius.model.bo.TeamRefundSuccessBO;
import com.sirius.model.bo.TradeRefundOrderBO;
import com.sirius.service.trade.refund.AbstractRefundOrderStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 已支付、已成团退单策略：订单明细 status 1 → 2，拼团组队 lock_count - 1、complete_count - 1，
 * 非末笔退单将团置为 COMPLETE_FAIL(3)，末笔退单（completeCount == 1）将团置为 fail(2)；
 * 消费退单 MQ 时因队伍已成团结束，严禁恢复 Redis 锁单量。
 */
@Slf4j
@Service("paidTeam2RefundStrategy")
public class PaidTeam2RefundStrategy extends AbstractRefundOrderStrategy {

    @Override
    protected String refundDesc() {
        return "已支付，已成团";
    }

    @Override
    protected NotifyTaskBO doRefundOrder(TradeRefundOrderBO refundOrder) {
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

        return tradeRepository.paidTeam2Refund(refundOrder, -1, -1, targetTeamStatus);
    }

    @Override
    public void reverseStock(TeamRefundSuccessBO teamRefundSuccess) {
        log.info("退单；已支付、已成团，队伍组队结束，不需要恢复锁单量 userId:{} activityId:{} teamId:{} orderId:{}",
                teamRefundSuccess.getUserId(), teamRefundSuccess.getActivityId(),
                teamRefundSuccess.getTeamId(), teamRefundSuccess.getOrderId());
    }

}
