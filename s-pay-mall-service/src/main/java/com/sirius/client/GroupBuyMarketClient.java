package com.sirius.client;

import com.sirius.model.dto.response.Response;
import com.sirius.common.exception.AppException;
import com.sirius.model.MarketPayDiscount;
import com.sirius.model.dto.request.LockMarketPayOrderRequestDTO;
import com.sirius.model.dto.request.RefundMarketPayOrderRequestDTO;
import com.sirius.model.dto.request.SettlementMarketPayOrderRequestDTO;
import com.sirius.model.dto.response.LockMarketPayOrderResponseDTO;
import com.sirius.model.dto.response.RefundMarketPayOrderResponseDTO;
import com.sirius.model.dto.response.SettlementMarketPayOrderResponseDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.Date;

/**
 * 拼团营销服务客户端实现：把网络响应转换成业务对象，不静默吞掉锁单、结算或退单失败。
 */
@Slf4j
@Component
public class GroupBuyMarketClient implements IGroupBuyMarketClient {

    private final IGroupBuyMarketService groupBuyMarketService;

    @Value("${app.config.group-buy-market.source}")
    private String source;
    @Value("${app.config.group-buy-market.channel}")
    private String channel;

    public GroupBuyMarketClient(IGroupBuyMarketService groupBuyMarketService) {
        this.groupBuyMarketService = groupBuyMarketService;
    }

    @Override
    public MarketPayDiscount lockMarketPayOrder(String userId, String teamId, Long activityId,
                                                String productId, String orderId) {
        LockMarketPayOrderRequestDTO request = new LockMarketPayOrderRequestDTO();
        request.setUserId(userId);
        request.setTeamId(teamId);
        request.setActivityId(activityId);
        request.setGoodsId(productId);
        request.setSource(source);
        request.setChannel(channel);
        request.setOutTradeNo(orderId);
        request.setNotifyConfig(LockMarketPayOrderRequestDTO.NotifyConfig.builder()
                .notifyType("MQ")
                .build());

        try {
            retrofit2.Response<Response<LockMarketPayOrderResponseDTO>> http = groupBuyMarketService
                    .lockMarketPayOrder(request).execute();
            if (!http.isSuccessful()) {
                if (http.errorBody() != null) http.errorBody().close();
                throw new AppException("MKT_HTTP", "营销服务HTTP调用失败");
            }
            Response<LockMarketPayOrderResponseDTO> body = http.body();
            if (body == null) throw new AppException("MKT_RESPONSE", "营销服务返回空响应");
            if (!"0000".equals(body.getCode())) {
                throw new AppException("MKT_REJECTED", "营销锁单失败：" + body.getInfo());
            }
            LockMarketPayOrderResponseDTO data = body.getData();
            if (data == null || data.getOriginalPrice() == null
                    || data.getDeductionPrice() == null || data.getPayPrice() == null
                    || data.getOriginalPrice().compareTo(BigDecimal.ZERO) <= 0
                    || data.getDeductionPrice().compareTo(BigDecimal.ZERO) < 0
                    || data.getPayPrice().compareTo(BigDecimal.ZERO) <= 0
                    || data.getOriginalPrice().compareTo(
                    data.getDeductionPrice().add(data.getPayPrice())) != 0) {
                throw new AppException("MKT_RESPONSE", "营销服务金额契约不完整或不一致");
            }
            return MarketPayDiscount.builder()
                    .originalPrice(data.getOriginalPrice())
                    .deductionPrice(data.getDeductionPrice())
                    .payPrice(data.getPayPrice())
                    .build();
        } catch (IOException e) {
            throw new AppException("MKT_NETWORK", "营销服务连接失败，未创建支付单", e);
        }
    }

    @Override
    public void settlementMarketPayOrder(String userId, String orderId, Date payTime) {
        SettlementMarketPayOrderRequestDTO request = new SettlementMarketPayOrderRequestDTO();
        request.setSource(source);
        request.setChannel(channel);
        request.setUserId(userId);
        request.setOutTradeNo(orderId);
        request.setOutTradeTime(payTime);

        try {
            retrofit2.Response<Response<SettlementMarketPayOrderResponseDTO>> http =
                    groupBuyMarketService.settlementMarketPayOrder(request).execute();
            if (!http.isSuccessful()) {
                if (http.errorBody() != null) http.errorBody().close();
                throw new AppException("MKT_HTTP", "营销结算HTTP调用失败");
            }
            Response<SettlementMarketPayOrderResponseDTO> body = http.body();
            if (body == null) throw new AppException("MKT_RESPONSE", "营销结算返回空响应");
            if (!"0000".equals(body.getCode())) {
                throw new AppException("MKT_REJECTED", "营销结算失败：" + body.getInfo());
            }
            SettlementMarketPayOrderResponseDTO data = body.getData();
            if (data == null || !orderId.equals(data.getOutTradeNo())
                    || !userId.equals(data.getUserId())
                    || data.getTeamId() == null || data.getActivityId() == null) {
                throw new AppException("MKT_RESPONSE", "营销结算响应与本单不匹配");
            }
        } catch (IOException e) {
            throw new AppException("MKT_NETWORK", "营销结算连接失败", e);
        }
    }

    @Override
    public void refundMarketPayOrder(String userId, String orderId) {
        RefundMarketPayOrderRequestDTO request = RefundMarketPayOrderRequestDTO.builder()
                .source(source)
                .channel(channel)
                .userId(userId)
                .outTradeNo(orderId)
                .build();

        try {
            retrofit2.Response<Response<RefundMarketPayOrderResponseDTO>> http =
                    groupBuyMarketService.refundMarketPayOrder(request).execute();
            if (!http.isSuccessful()) {
                if (http.errorBody() != null) http.errorBody().close();
                throw new AppException("MKT_HTTP", "营销退单HTTP调用失败");
            }
            Response<RefundMarketPayOrderResponseDTO> body = http.body();
            if (body == null) {
                throw new AppException("MKT_RESPONSE", "营销退单返回空响应");
            }
            if (!"0000".equals(body.getCode())) {
                throw new AppException("MKT_REJECTED", "营销退单失败：" + body.getInfo());
            }
            RefundMarketPayOrderResponseDTO data = body.getData();
            boolean validBehavior = data != null
                    && ("success".equals(data.getCode()) || "repeat".equals(data.getCode()));
            if (!validBehavior || !userId.equals(data.getUserId())) {
                throw new AppException("MKT_RESPONSE", "营销退单响应与本单不匹配");
            }
            log.info("营销退单调用完成 userId={} orderId={} teamId={} behavior={}",
                    userId, orderId, data.getTeamId(), data.getCode());
        } catch (IOException e) {
            throw new AppException("MKT_NETWORK", "营销退单连接失败", e);
        }
    }

}
