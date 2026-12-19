package com.sirius.model.bo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 拼团退单成功 MQ 消息业务对象（对应 topic.team_refund 载荷）。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TeamRefundSuccessBO {

    /** 退单类型编码（unpaid_unlock / paid_unformed / paid_formed） */
    private String type;

    /** 用户ID */
    private String userId;

    /** 拼单组队ID */
    private String teamId;

    /** 活动ID */
    private Long activityId;

    /** 预购订单ID */
    private String orderId;

    /** 外部交易单号（供商城侧消费退单 MQ 按单号触发退款） */
    private String outTradeNo;

}
