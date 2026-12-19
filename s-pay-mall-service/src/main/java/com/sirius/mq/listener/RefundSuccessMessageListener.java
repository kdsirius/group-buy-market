package com.sirius.mq.listener;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONException;
import com.sirius.model.TeamRefundNotifyBO;
import com.sirius.mq.message.TeamRefundSuccessMessage;
import com.sirius.service.order.IOrderService;
import com.sirius.service.order.impl.OrderServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 拼团退单成功 MQ 消费者：监听商城独立退单队列，隔离不可重试毒消息并驱动未支付关单/已支付原路退款。
 */
@Slf4j
@Component
public class RefundSuccessMessageListener {

    private static final Set<String> SUPPORTED_TYPES = new HashSet<>(Arrays.asList(
            OrderServiceImpl.REFUND_TYPE_UNPAID_UNLOCK,
            OrderServiceImpl.REFUND_TYPE_PAID_UNFORMED,
            OrderServiceImpl.REFUND_TYPE_PAID_FORMED
    ));

    @Resource
    private IOrderService orderService;

    @RabbitListener(
            ackMode = "AUTO",
            bindings = @QueueBinding(
                    value = @Queue(
                            value = "${spring.rabbitmq.config.consumer.topic_team_refund.queue}",
                            durable = "true"),
                    exchange = @Exchange(
                            value = "${spring.rabbitmq.config.consumer.topic_team_refund.exchange}",
                            type = ExchangeTypes.TOPIC,
                            durable = "true"),
                    key = "${spring.rabbitmq.config.consumer.topic_team_refund.routing_key}"
            )
    )
    public void listener(String message) {
        if (StringUtils.isBlank(message)) {
            log.error("拼团退单MQ毒消息（空消息体），告警跳过");
            return;
        }

        TeamRefundSuccessMessage payload;
        try {
            payload = JSON.parseObject(message, TeamRefundSuccessMessage.class);
        } catch (JSONException e) {
            log.error("拼团退单MQ毒消息（JSON解析失败），告警跳过 message={}", message, e);
            return;
        }

        if (payload == null
                || StringUtils.isAnyBlank(payload.getType(), payload.getUserId(), payload.getOutTradeNo())) {
            log.error("拼团退单MQ毒消息（缺少type/userId/outTradeNo），告警跳过 message={}", message);
            return;
        }

        String type = payload.getType().trim();
        if (!SUPPORTED_TYPES.contains(type)) {
            log.error("拼团退单MQ毒消息（非法退单类型 type={}），告警跳过 message={}", type, message);
            return;
        }

        TeamRefundNotifyBO notifyBO = TeamRefundNotifyBO.builder()
                .type(type)
                .userId(payload.getUserId().trim())
                .teamId(payload.getTeamId())
                .activityId(payload.getActivityId())
                .orderId(payload.getOrderId())
                .outTradeNo(payload.getOutTradeNo().trim())
                .build();

        try {
            log.info("收到拼团退单MQ通知 type={} userId={} outTradeNo={} teamId={}",
                    notifyBO.getType(), notifyBO.getUserId(), notifyBO.getOutTradeNo(), notifyBO.getTeamId());
            orderService.handleMarketRefundNotify(notifyBO);
        } catch (Exception e) {
            log.error("拼团退单MQ消费异常，重抛等待RabbitMQ重试 message={}", message, e);
            throw e;
        }
    }

}
