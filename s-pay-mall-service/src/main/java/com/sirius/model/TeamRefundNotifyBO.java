package com.sirius.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 拼团退单 MQ 通知业务对象（纯内部 BO，隔离 RabbitMQ 协议消息对象）。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TeamRefundNotifyBO {

    /** 退单类型：unpaid_unlock / paid_unformed / paid_formed */
    private String type;

    /** 用户ID */
    private String userId;

    /** 拼团组队ID */
    private String teamId;

    /** 拼团活动ID */
    private Long activityId;

    /** 拼团侧预购订单ID */
    private String orderId;

    /** 商城外部交易单号（对应 pay_order.order_id） */
    private String outTradeNo;

}
