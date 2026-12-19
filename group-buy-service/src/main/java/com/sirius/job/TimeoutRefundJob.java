package com.sirius.job;

import com.sirius.client.redis.IRedisService;
import com.sirius.common.Constants;
import com.sirius.model.bo.TradeRefundBO;
import com.sirius.model.bo.TradeRefundResultBO;
import com.sirius.model.bo.UserGroupBuyOrderDetailBO;
import com.sirius.service.trade.ITradeRefundService;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 超时未支付拼团锁单自动退单定时任务。
 * <ul>
 *     <li>多实例并发触发时通过 Redisson 分布式锁（看门狗自动续期）保证同一轮仅单实例执行；</li>
 *     <li>单笔退单失败异常隔离，不中断整批扫描；</li>
 *     <li>空扫描时仅输出 debug 日志，避免本地开发控制台刷屏，且支持配置关闭或调整频率。</li>
 * </ul>
 */
@Slf4j
@Component
public class TimeoutRefundJob {

    @Resource
    private ITradeRefundService tradeRefundService;

    @Resource
    private IRedisService redisService;

    @Value("${group-buy.job.timeout-refund.enabled:true}")
    private boolean enabled = true;

    @Scheduled(cron = "${group-buy.job.timeout-refund.cron:0 */5 * * * ?}")
    public void exec() {
        if (!enabled) {
            return;
        }

        RLock lock = redisService.getLock(Constants.TIMEOUT_REFUND_JOB_LOCK_KEY);
        try {
            // 最多等待 3 秒；leaseTime <= 0 时由 Redisson 看门狗自动续期，防止批处理耗时较长时提前丢锁
            boolean locked = lock.tryLock(3, 0, TimeUnit.SECONDS);
            if (!locked) {
                log.debug("超时退单定时任务未抢到分布式锁，跳过本次执行");
                return;
            }

            List<UserGroupBuyOrderDetailBO> timeoutOrders = tradeRefundService.queryTimeoutUnpaidOrderList();
            if (timeoutOrders == null || timeoutOrders.isEmpty()) {
                log.debug("超时退单定时任务未发现超时未支付订单");
                return;
            }

            int successCount = 0;
            int repeatCount = 0;
            int failCount = 0;

            for (UserGroupBuyOrderDetailBO orderDetail : timeoutOrders) {
                try {
                    TradeRefundBO refund = TradeRefundBO.builder()
                            .userId(orderDetail.getUserId())
                            .outTradeNo(orderDetail.getOutTradeNo())
                            .source(orderDetail.getSource())
                            .channel(orderDetail.getChannel())
                            .build();
                    TradeRefundResultBO result = tradeRefundService.refundOrder(refund);
                    if (result != null && TradeRefundResultBO.Behavior.REPEAT.equals(result.getBehavior())) {
                        repeatCount++;
                    } else {
                        successCount++;
                    }
                } catch (Exception e) {
                    failCount++;
                    log.error("超时未支付订单自动退单失败 userId:{} teamId:{} outTradeNo:{}",
                            orderDetail.getUserId(), orderDetail.getTeamId(), orderDetail.getOutTradeNo(), e);
                }
            }

            log.info("超时退单定时任务执行完成 total:{} success:{} repeat:{} fail:{}",
                    timeoutOrders.size(), successCount, repeatCount, failCount);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("超时退单定时任务获取锁被中断", e);
        } catch (Exception e) {
            log.error("超时退单定时任务执行异常", e);
        } finally {
            if (lock != null && lock.isLocked() && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

}
