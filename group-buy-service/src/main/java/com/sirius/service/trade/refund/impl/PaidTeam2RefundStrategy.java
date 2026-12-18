package com.sirius.service.trade.refund.impl;

import com.sirius.model.bo.TradeRefundOrderBO;
import com.sirius.service.trade.refund.IRefundOrderStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 已支付、已成团退单策略占位（将在 42/2-28 实现锁单量-1、完成量-1、团状态迁移与退单 MQ 通知）。
 * 显式抛出 UnsupportedOperationException 快速失败，防止静默返回假 SUCCESS。
 */
@Slf4j
@Service("paidTeam2RefundStrategy")
public class PaidTeam2RefundStrategy implements IRefundOrderStrategy {

    @Override
    public void refundOrder(TradeRefundOrderBO refundOrder) {
        log.warn("退单；已支付，已成团策略尚未实现 userId:{} teamId:{} orderId:{}",
                refundOrder.getUserId(), refundOrder.getTeamId(), refundOrder.getOrderId());
        throw new UnsupportedOperationException("已支付已成团退单策略尚未实现，将在后续章节补充");
    }

}
