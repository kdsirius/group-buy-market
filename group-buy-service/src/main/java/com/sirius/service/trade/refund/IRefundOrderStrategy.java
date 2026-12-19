package com.sirius.service.trade.refund;

import com.sirius.model.bo.TeamRefundSuccessBO;
import com.sirius.model.bo.TradeRefundOrderBO;

/**
 * 退单策略接口。
 * <ul>
 *     <li>未支付、未成团：{@code unpaid2RefundStrategy}</li>
 *     <li>已支付、未成团：{@code paid2RefundStrategy}</li>
 *     <li>已支付、已成团：{@code paidTeam2RefundStrategy}</li>
 * </ul>
 */
public interface IRefundOrderStrategy {

    /**
     * 按具体逆向场景执行退单逻辑。
     */
    void refundOrder(TradeRefundOrderBO refundOrder) throws Exception;

    /**
     * 消费退单成功消息后按场景决定是否恢复 Redis 锁单量。
     */
    void reverseStock(TeamRefundSuccessBO teamRefundSuccess) throws Exception;

}
