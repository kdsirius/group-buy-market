package com.sirius.mq.publisher;

import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 商城侧 RabbitMQ 消息发布器：统一使用持久化消息投递到商城交换机。
 */
@Slf4j
@Component
public class RabbitMessagePublisher {
    @Resource
    private RabbitTemplate rabbitTemplate;

    @Value("${spring.rabbitmq.config.producer.exchange}")
    private String exchangeName;

    /**
     * 向商城交换机发布持久化文本消息；发送异常必须上抛，不能吞掉，以便上游触发重试。
     */
    public void publish(String routingKey, String message) {
        try {
            rabbitTemplate.convertAndSend(exchangeName, routingKey, message, msg -> {
                // 队列持久化之外，消息本身也标记持久化，降低 Broker 重启丢消息风险。
                msg.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                return msg;
            });
        } catch (Exception e) {
            log.error("商城发送 RabbitMQ 消息失败 exchange:{} routingKey:{} message:{}",
                    exchangeName, routingKey, message, e);
            throw e;
        }
    }
}
