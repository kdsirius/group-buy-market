package com.sirius.client;

import com.sirius.model.MarketPayDiscount;

import java.util.Date;

/** 拼团营销服务客户端；业务层不依赖 HTTP DTO 或 Retrofit。 */
public interface IGroupBuyMarketClient {

    /**
     * 为商城 orderId 锁定营销价，teamId 为空开团，否则参团。
     * 成功返回金额快照；拒绝、网络异常或非法响应均抛异常，不能返回 null 降级原价。
     */
    MarketPayDiscount lockMarketPayOrder(String userId, String teamId,
                                         Long activityId, String productId, String orderId);

    /** 单笔支付通知拼团；失败抛异常，不能记日志后当作成功返回。 */
    void settlementMarketPayOrder(String userId, String orderId, Date payTime);

    /**
     * 通知拼团服务执行营销退单；兼容拼团侧首次成功（success）与幂等重入（repeat），
     * 网络/HTTP/业务拒绝/非法响应均抛 AppException，严禁静默吞异常。
     */
    void refundMarketPayOrder(String userId, String orderId);

}
