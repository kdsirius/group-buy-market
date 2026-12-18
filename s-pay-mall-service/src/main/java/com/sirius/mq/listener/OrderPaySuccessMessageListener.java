package com.sirius.mq.listener;

import com.alibaba.fastjson2.JSON;
import com.sirius.mq.message.OrderPaySuccessMessage;
import com.sirius.service.goods.IGoodsService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 商城订单履约消费者：消费支付/成团结算消息，驱动模拟发货并推进 DEAL_DONE。
 */
@Slf4j
@Component
public class OrderPaySuccessMessageListener {
    @Resource
    private IGoodsService goodsService;

    @RabbitListener(
            ackMode = "AUTO",
            bindings = @QueueBinding(
                    value = @Queue(
                            value = "${spring.rabbitmq.config.consumer.topic_order_pay_success.queue}",
                            durable = "true"),
                    exchange = @Exchange(
                            value = "${spring.rabbitmq.config.consumer.topic_order_pay_success.exchange}",
                            type = ExchangeTypes.TOPIC,
                            durable = "true"),
                    key = "${spring.rabbitmq.config.consumer.topic_order_pay_success.routing_key}"
            )
    )
    public void listener(String message) {
        try {
            log.info("收到订单履约MQ消息 {}", message);
            OrderPaySuccessMessage paySuccessMessage = JSON.parseObject(message, OrderPaySuccessMessage.class);
            if (paySuccessMessage == null || StringUtils.isBlank(paySuccessMessage.getOrderId())) {
                throw new IllegalArgumentException("订单履约MQ消息缺少 orderId");
            }
            log.info("模拟发货（如发货、充值、开会员），单号:{}", paySuccessMessage.getOrderId());
            goodsService.changeOrderDealDone(paySuccessMessage.getOrderId());
        } catch (Exception e) {
            log.error("订单履约MQ消费失败 {}", message, e);
            // 不能吞异常；抛回容器才会触发 RabbitMQ 重投。
            throw e;
        }
    }
}
