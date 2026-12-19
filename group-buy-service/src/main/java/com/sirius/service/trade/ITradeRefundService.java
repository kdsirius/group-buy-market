package com.sirius.service.trade;

import com.sirius.model.bo.TeamRefundSuccessBO;
import com.sirius.model.bo.TradeRefundBO;
import com.sirius.model.bo.TradeRefundResultBO;

/**
 * 拼团交易逆向退单服务接口。
 */
public interface ITradeRefundService {

    /**
     * 执行交易退单（按团状态与订单状态路由到对应退单策略）。
     */
    TradeRefundResultBO refundOrder(TradeRefundBO refund) throws Exception;

    /**
     * 消费退单成功 MQ 后按退单类型分流策略，幂等恢复拼团队伍 Redis 锁单量。
     */
    void restoreTeamLockStock(TeamRefundSuccessBO teamRefundSuccess) throws Exception;

}
