package com.sirius.service.trade.impl;

import com.sirius.common.enums.GroupBuyOrderStatus;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import com.sirius.model.bo.GroupBuyTeamBO;
import com.sirius.model.bo.MarketPayOrderBO;
import com.sirius.model.bo.TeamRefundSuccessBO;
import com.sirius.model.bo.TradeRefundBO;
import com.sirius.model.bo.TradeRefundOrderBO;
import com.sirius.model.bo.TradeRefundResultBO;
import com.sirius.model.bo.UserGroupBuyOrderDetailBO;
import com.sirius.model.enums.RefundType;
import com.sirius.model.enums.TradeOrderStatus;
import com.sirius.repository.TradeRepository;
import com.sirius.service.trade.ITradeRefundService;
import com.sirius.service.trade.refund.IRefundOrderStrategy;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 拼团交易逆向退单服务实现：通过 RefundType 枚举策略矩阵将不同状态组合分发给对应策略 Bean。
 */
@Slf4j
@Service
public class TradeRefundServiceImpl implements ITradeRefundService {

    private final TradeRepository tradeRepository;

    private final Map<String, IRefundOrderStrategy> refundOrderStrategyMap;

    public TradeRefundServiceImpl(TradeRepository tradeRepository,
                                  Map<String, IRefundOrderStrategy> refundOrderStrategyMap) {
        this.tradeRepository = tradeRepository;
        this.refundOrderStrategyMap = refundOrderStrategyMap;
    }

    @Override
    public TradeRefundResultBO refundOrder(TradeRefundBO refund) throws Exception {
        if (refund == null
                || StringUtils.isBlank(refund.getUserId())
                || StringUtils.isBlank(refund.getOutTradeNo())) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER);
        }

        log.info("逆向流程，退单操作 userId:{} outTradeNo:{}", refund.getUserId(), refund.getOutTradeNo());

        // 1. 查询外部交易单（不限状态），获取 orderId、teamId 与当前明细状态
        MarketPayOrderBO order = tradeRepository.queryMarketPayOrderByOutTradeNo(
                refund.getUserId(), refund.getOutTradeNo());
        if (order == null) {
            log.warn("逆向流程，未查询到对应拼团锁单记录 userId:{} outTradeNo:{}",
                    refund.getUserId(), refund.getOutTradeNo());
            throw new AppException(ResponseCode.E0104);
        }

        TradeOrderStatus orderStatus = order.getTradeOrderStatus();
        String teamId = order.getTeamId();
        String orderId = order.getOrderId();

        // 2. 幂等短路：已完成退单直接返回 REPEAT，不再查团表也不重复扣减
        if (TradeOrderStatus.CLOSE.equals(orderStatus)) {
            log.info("逆向流程，退单操作(幂等-重复退单) userId:{} outTradeNo:{}",
                    refund.getUserId(), refund.getOutTradeNo());
            return TradeRefundResultBO.builder()
                    .userId(refund.getUserId())
                    .orderId(orderId)
                    .teamId(teamId)
                    .behavior(TradeRefundResultBO.Behavior.REPEAT)
                    .build();
        }

        // 3. 查询拼团组队状态
        GroupBuyTeamBO team = tradeRepository.queryGroupBuyTeamByTeamId(teamId);
        if (team == null) {
            log.warn("逆向流程，未查询到拼团组队记录 userId:{} teamId:{} outTradeNo:{}",
                    refund.getUserId(), teamId, refund.getOutTradeNo());
            throw new AppException(ResponseCode.E0104);
        }
        GroupBuyOrderStatus teamStatus = team.getStatus();

        // 4. 枚举策略路由：由「团状态 × 明细状态」定位唯一策略 Bean 并执行退单
        RefundType refundType = RefundType.getRefundType(teamStatus, orderStatus);
        IRefundOrderStrategy strategy = refundOrderStrategyMap.get(refundType.getStrategy());
        if (strategy == null) {
            log.error("逆向流程，未找到对应的退单策略 Bean strategy:{}", refundType.getStrategy());
            throw new AppException(ResponseCode.E0107);
        }

        strategy.refundOrder(TradeRefundOrderBO.builder()
                .userId(refund.getUserId())
                .orderId(orderId)
                .teamId(teamId)
                .activityId(team.getActivityId())
                .outTradeNo(refund.getOutTradeNo())
                .build());

        return TradeRefundResultBO.builder()
                .userId(refund.getUserId())
                .orderId(orderId)
                .teamId(teamId)
                .behavior(TradeRefundResultBO.Behavior.SUCCESS)
                .build();
    }

    @Override
    public void restoreTeamLockStock(TeamRefundSuccessBO teamRefundSuccess) throws Exception {
        if (teamRefundSuccess == null) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER);
        }

        log.info("逆向流程，恢复锁单量 type:{} userId:{} activityId:{} teamId:{} orderId:{}",
                teamRefundSuccess.getType(), teamRefundSuccess.getUserId(),
                teamRefundSuccess.getActivityId(), teamRefundSuccess.getTeamId(),
                teamRefundSuccess.getOrderId());

        RefundType refundType = RefundType.getByCode(teamRefundSuccess.getType());
        IRefundOrderStrategy strategy = refundOrderStrategyMap.get(refundType.getStrategy());
        if (strategy == null) {
            log.error("逆向流程，未找到对应的锁单量恢复策略 Bean strategy:{}", refundType.getStrategy());
            throw new AppException(ResponseCode.E0107);
        }

        strategy.reverseStock(teamRefundSuccess);
    }

    @Override
    public List<UserGroupBuyOrderDetailBO> queryTimeoutUnpaidOrderList() {
        return tradeRepository.queryTimeoutUnpaidOrderList();
    }

}
