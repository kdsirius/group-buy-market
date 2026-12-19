package com.sirius.service.trade.refund.impl;

import com.sirius.model.bo.NotifyTaskBO;
import com.sirius.model.bo.TeamRefundSuccessBO;
import com.sirius.model.bo.TradeRefundOrderBO;
import com.sirius.service.trade.refund.AbstractRefundOrderStrategy;
import org.springframework.stereotype.Service;

/**
 * 未支付、未成团退单策略：订单明细 status 0 → 2，拼团组队 lock_count - 1，
 * 同事务写入退单 MQ 通知任务并在提交后由基类模板异步即时派发；消费退单 MQ 时恢复 Redis 锁单量。
 */
@Service("unpaid2RefundStrategy")
public class Unpaid2RefundStrategy extends AbstractRefundOrderStrategy {

    @Override
    protected String refundDesc() {
        return "未支付，未成团";
    }

    @Override
    protected NotifyTaskBO doRefundOrder(TradeRefundOrderBO refundOrder) {
        return tradeRepository.unpaid2Refund(refundOrder, -1);
    }

    @Override
    public void reverseStock(TeamRefundSuccessBO teamRefundSuccess) {
        doReverseStock(teamRefundSuccess, "未支付，未成团，恢复锁单库存");
    }

}
