package com.sirius.job;

import com.sirius.service.order.IOrderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.List;

/**
 * 超时关单：30 分钟未付款的 PAY_WAIT 单关闭。
 */
@Slf4j
@Component
public class TimeoutCloseOrderJob {
    @Resource
    private IOrderService orderService;

    /**
     * 每 10 分钟扫一次。
     */
    @Scheduled(cron = "0 0/10 * * * ?")
    public void exec() {
        try {
            List<String> orderIds = orderService.queryTimeoutCloseOrderList();
            if (orderIds == null || orderIds.isEmpty()) return;

            for (String orderId : orderIds) {
                boolean closed = orderService.changeOrderClose(orderId);
                log.info("超时关单 orderId={} closed={}", orderId, closed);
            }
        } catch (Exception e) {
            log.error("超时关单任务执行失败", e);
        }
    }
}
