package com.sirius.job;

import com.alipay.api.AlipayClient;
import com.alipay.api.domain.AlipayTradeQueryModel;
import com.alipay.api.request.AlipayTradeQueryRequest;
import com.alipay.api.response.AlipayTradeQueryResponse;
import com.sirius.service.order.IOrderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.List;

/**
 * 查单补单：回调没到/没处理成功时，主动向支付宝求证并推进订单（仅 alipay 模式启用）。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "alipay", name = "mode", havingValue = "alipay", matchIfMissing = true)
public class NoPayNotifyOrderJob {
    @Resource
    private IOrderService orderService;

    @Resource
    private AlipayClient alipayClient;

    /**
     * 每 3 秒扫一次超 1 分钟还 PAY_WAIT 的单（给正常回调留足到达时间）。
     */
    @Scheduled(cron = "0/3 * * * * ?")
    public void exec() {
        try {
            List<String> orderIds = orderService.queryNoPayNotifyOrder();
            if (orderIds == null || orderIds.isEmpty()) return;

            for (String orderId : orderIds) {
                AlipayTradeQueryRequest request = new AlipayTradeQueryRequest();
                AlipayTradeQueryModel bizModel = new AlipayTradeQueryModel();
                bizModel.setOutTradeNo(orderId);
                request.setBizModel(bizModel);

                AlipayTradeQueryResponse response = alipayClient.execute(request);
                // code=10000 只说明"查询接口调用成功"；付没付款要看 tradeStatus（坑二）
                if ("10000".equals(response.getCode())
                        && "TRADE_SUCCESS".equals(response.getTradeStatus())) {
                    log.info("查单补单：支付宝确认已支付，推进订单 orderId={}", orderId);
                    orderService.changeOrderPaySuccess(orderId, response.getSendPayDate());
                }
            }
        } catch (Exception e) {
            log.error("查单补单任务执行失败", e);
        }
    }
}
