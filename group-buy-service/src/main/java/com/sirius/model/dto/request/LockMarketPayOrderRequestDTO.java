package com.sirius.model.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 营销支付锁单请求对象。
 */
@Data
public class LockMarketPayOrderRequestDTO {

    /** 用户ID */
    private String userId;
    /** 拼单组队ID - 可为空，为空则创建新组队ID */
    private String teamId;
    /** 活动ID */
    private Long activityId;
    /** 商品ID */
    private String goodsId;
    /** 渠道 */
    private String source;
    /** 来源 */
    private String channel;
    /** 外部交易单号 */
    private String outTradeNo;
    /** 开团时约定的通知配置 */
    private NotifyConfig notifyConfig;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NotifyConfig {
        /** HTTP 或 MQ。 */
        private String notifyType;
        /** 仅 HTTP 使用；MQ 时路由键由服务端固定为 topic.team_success。 */
        private String notifyUrl;
    }
}
