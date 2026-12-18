package com.sirius.mq.message;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 商城订单待履约（模拟发货）MQ 消息体。
 * 普通单支付成功、拼团单成团结算完成后都会发送此消息，由发货消费者异步推进到 DEAL_DONE。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderPaySuccessMessage {
    /** 商城订单号，对应 pay_order.order_id。 */
    private String orderId;
}
