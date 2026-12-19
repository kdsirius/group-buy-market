package com.sirius.mq.message;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 拼团退单成功 MQ 协议消息（对应 group_buy_market_exchange / topic.team_refund 载荷）。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TeamRefundSuccessMessage {

    /** 退单类型：unpaid_unlock / paid_unformed / paid_formed */
    private String type;

    /** 用户ID */
    private String userId;

    /** 拼单组队ID */
    private String teamId;

    /** 活动ID */
    private Long activityId;

    /** 拼团预购订单ID */
    private String orderId;

    /** 外部交易单号（商城订单号） */
    private String outTradeNo;

}
