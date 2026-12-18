package com.sirius.mq.listener;

import com.alibaba.fastjson2.JSON;
import com.sirius.model.dto.request.NotifyRequestDTO;
import com.sirius.service.order.IOrderService;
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
 * 拼团成团消息消费者：接收拼团服务发出的成团通知，驱动商城营销订单进入结算与发货流程。
 */
@Slf4j
@Component
public class TeamSuccessMessageListener {
    @Resource
    private IOrderService orderService;

    @RabbitListener(
            ackMode = "AUTO",
            bindings = @QueueBinding(
                    value = @Queue(
                            value = "${spring.rabbitmq.config.consumer.topic_team_success.queue}",
                            durable = "true"),
                    exchange = @Exchange(
                            value = "${spring.rabbitmq.config.consumer.topic_team_success.exchange}",
                            type = ExchangeTypes.TOPIC,
                            durable = "true"),
                    key = "${spring.rabbitmq.config.consumer.topic_team_success.routing_key}"
            )
    )
    public void listener(String message) {
        try {
            NotifyRequestDTO request = JSON.parseObject(message, NotifyRequestDTO.class);
            if (request == null || StringUtils.isBlank(request.getTeamId())) {
                throw new IllegalArgumentException("拼团成团MQ消息缺少 teamId");
            }
            log.info("拼团回调，组队完成，结算开始 {}", JSON.toJSONString(request));
            orderService.changeOrderMarketSettlement(request.getOutTradeNoList());
        } catch (Exception e) {
            log.error("拼团回调，组队完成，结算失败 {}", message, e);
            // 不能吞异常；抛回容器才能进入当前 RabbitMQ 的重投边界。
            throw e;
        }
    }
}
