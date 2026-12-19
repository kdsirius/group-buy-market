package com.sirius.mq.listener;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONException;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import com.sirius.model.bo.TeamRefundSuccessBO;
import com.sirius.service.trade.ITradeRefundService;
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
 * 拼团侧退单成功 RabbitMQ 消费者：消费 topic.team_refund 驱动 Redis 锁单量幂等恢复。
 * <ul>
 *     <li>不可重试的毒消息（空消息、畸形 JSON、未知退单类型）打 error 告警并确认消费跳过，避免无死信队列时无限重投；</li>
 *     <li>Redis 抖动等可恢复异常向上抛出，触发 RabbitMQ 重试，配合订单级防重锁保障最终一致。</li>
 * </ul>
 */
@Slf4j
@Component
public class RefundSuccessMessageListener {

    @Resource
    private ITradeRefundService tradeRefundService;

    @RabbitListener(
            ackMode = "AUTO",
            bindings = @QueueBinding(
                    value = @Queue(
                            value = "${spring.rabbitmq.config.producer.topic_team_refund.queue}",
                            durable = "true"),
                    exchange = @Exchange(
                            value = "${spring.rabbitmq.config.producer.exchange}",
                            type = ExchangeTypes.TOPIC,
                            durable = "true"),
                    key = "${spring.rabbitmq.config.producer.topic_team_refund.routing_key}"
            )
    )
    public void listener(String message) {
        log.info("接收消息（退单成功）- 恢复拼团队伍锁单量:{}", message);
        if (StringUtils.isBlank(message)) {
            log.error("接收消息（退单成功）- 空消息体，已跳过避免无限重试");
            return;
        }

        TeamRefundSuccessBO teamRefundSuccess;
        try {
            teamRefundSuccess = JSON.parseObject(message, TeamRefundSuccessBO.class);
        } catch (JSONException e) {
            log.error("接收消息（退单成功）- 消息 JSON 解析失败，已跳过避免无限重试 message:{}", message, e);
            return;
        }
        if (teamRefundSuccess == null) {
            log.error("接收消息（退单成功）- 反序列化结果为空，已跳过避免无限重试 message:{}", message);
            return;
        }

        try {
            tradeRefundService.restoreTeamLockStock(teamRefundSuccess);
        } catch (AppException e) {
            if (ResponseCode.ILLEGAL_PARAMETER.getCode().equals(e.getCode())
                    || ResponseCode.E0107.getCode().equals(e.getCode())) {
                log.error("接收消息（退单成功）- 非法退单消息载荷，已跳过避免无限重试 code:{} info:{} message:{}",
                        e.getCode(), e.getInfo(), message);
                return;
            }
            log.error("接收消息（退单成功）- 业务异常触发重试 message:{}", message, e);
            throw new RuntimeException(e);
        } catch (Exception e) {
            log.error("接收消息（退单成功）- 恢复拼团队伍锁单量失败，触发 MQ 重试 message:{}", message, e);
            throw new RuntimeException(e);
        }
    }

}
