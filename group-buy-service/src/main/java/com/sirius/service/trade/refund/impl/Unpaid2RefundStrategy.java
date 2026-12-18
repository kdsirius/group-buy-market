package com.sirius.service.trade.refund.impl;

import com.sirius.model.bo.TradeRefundOrderBO;
import com.sirius.repository.TradeRepository;
import com.sirius.service.trade.refund.IRefundOrderStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;

/**
 * 未支付、未成团退单策略：订单明细 status 0 → 2，拼团组队 lock_count - 1。
 */
@Slf4j
@Service("unpaid2RefundStrategy")
public class Unpaid2RefundStrategy implements IRefundOrderStrategy {

    @Resource
    private TradeRepository tradeRepository;

    @Override
    public void refundOrder(TradeRefundOrderBO refundOrder) {
        log.info("退单；未支付，未成团 userId:{} teamId:{} orderId:{}",
                refundOrder.getUserId(), refundOrder.getTeamId(), refundOrder.getOrderId());
        tradeRepository.unpaid2Refund(refundOrder, -1);
    }

}
