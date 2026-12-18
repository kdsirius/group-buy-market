package com.sirius.job;

import com.sirius.client.redis.IRedisService;
import com.sirius.common.Constants;
import com.sirius.service.trade.ITradeTaskService;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 拼团结算通知补偿任务。
 * 多实例同时触发时，同一轮只允许抢到 Redis 独占锁的实例执行任务主体。
 */
@Slf4j
@Component
public class GroupBuyNotifyJob {

    @Resource
    private ITradeTaskService tradeTaskService;

    @Resource
    private IRedisService redisService;

    @Scheduled(cron = "0/15 * * * * ?")
    public void exec() {
        RLock lock = redisService.getLock(Constants.GROUP_BUY_NOTIFY_JOB_LOCK_KEY);
        try {
            // 最多等待 3 秒；leaseTime <= 0 时由 Redisson 看门狗自动续期
            boolean locked = lock.tryLock(3, 0, TimeUnit.SECONDS);
            if (!locked) {
                return;
            }

            Map<String, Integer> map = tradeTaskService.execNotifyJob();

            // 日志优化，避免每15秒都发一条没用的日志
            for (Map.Entry<String, Integer> entry : map.entrySet()) {
                Integer value = entry.getValue();
                if (value > 0) {
                    log.info("通知任务执行结果:{}", map);
                    break;
                }
            }
        } catch (Exception e) {
            // 一轮失败要能看到原因，而不是让调度入口直接消失。
            log.error("通知任务执行失败", e);
        } finally {
            if (lock.isLocked() && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }
}
