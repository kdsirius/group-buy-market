package com.sirius.model.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 发往拼团服务的锁单请求；outTradeNo 必须是商城订单号。
 */
@Data
public class LockMarketPayOrderRequestDTO {
    private String userId;
    private String teamId;
    private Long activityId;
    private String goodsId;
    private String source;
    private String channel;
    private String outTradeNo;
    /** 通知方式配置，与拼团服务锁单协议对齐。 */
    private NotifyConfig notifyConfig;


    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NotifyConfig {
        /** 当前支持 HTTP、MQ。 */
        private String notifyType;
        /** 仅 HTTP 方式使用；MQ 方式为 null。 */
        private String notifyUrl;
    }
}
