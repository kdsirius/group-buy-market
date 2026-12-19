package com.sirius.service.trade.refund;

import com.alibaba.fastjson.JSON;
import com.sirius.model.bo.NotifyTaskBO;
import com.sirius.model.bo.TeamRefundSuccessBO;
import com.sirius.model.bo.TradeRefundOrderBO;
import com.sirius.repository.TradeRepository;
import com.sirius.service.trade.ITradeTaskService;
import lombok.extern.slf4j.Slf4j;

import javax.annotation.Resource;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 退单策略抽象基类（策略模式 + 模板方法模式）：
 * <ul>
 *     <li>统一沉淀公共依赖注入，消除三类具体策略的重复声明；</li>
 *     <li>通过模板方法 {@link #refundOrder(TradeRefundOrderBO)} 固化「入口日志 → 本地事务退单 → 提交后异步即时派发 MQ（异常隔离）」骨架；</li>
 *     <li>提供受保护的 {@link #doReverseStock(TeamRefundSuccessBO, String)} 复用 Redis 锁单量恢复逻辑，
 *     但保留 {@link #reverseStock(TeamRefundSuccessBO)} 为抽象方法，强制子类显式决定是否恢复库存，防止已成团场景误操作 Redis。</li>
 * </ul>
 */
@Slf4j
public abstract class AbstractRefundOrderStrategy implements IRefundOrderStrategy {

    @Resource
    protected TradeRepository tradeRepository;

    @Resource
    protected ITradeTaskService tradeTaskService;

    @Resource
    protected ThreadPoolExecutor threadPoolExecutor;

    /**
     * 退单主流程模板方法（不加 final 以兼容 Spring CGLIB 代理与 Mockito spy）。
     */
    @Override
    public void refundOrder(TradeRefundOrderBO refundOrder) {
        String desc = refundDesc();
        log.info("退单；{} userId:{} teamId:{} orderId:{}",
                desc, refundOrder.getUserId(), refundOrder.getTeamId(), refundOrder.getOrderId());

        // 1. 差异点：由具体策略在单一本地事务内完成明细/团表扣减与本地消息表写入
        NotifyTaskBO notifyTask = doRefundOrder(refundOrder);

        // 2. 固定收尾：事务已提交，异步触发即时 MQ 推送；异常隔离不回抛，由 GroupBuyNotifyJob 兜底补偿
        sendRefundNotifyMessage(notifyTask, refundOrder, desc);
    }

    /**
     * 当前退单策略的中文场景描述（用于统一日志标识）。
     */
    protected abstract String refundDesc();

    /**
     * 执行具体场景的本地事务退单并返回待即时派发的通知任务。
     */
    protected abstract NotifyTaskBO doRefundOrder(TradeRefundOrderBO refundOrder);

    /**
     * 事务提交后异步派发退单 MQ 通知任务。
     * 异步异常仅记 error 日志绝不回抛，避免影响已提交退单，失败由定时任务扫表补偿。
     */
    protected void sendRefundNotifyMessage(NotifyTaskBO notifyTask,
                                           TradeRefundOrderBO refundOrder,
                                           String refundDesc) {
        if (notifyTask == null) {
            return;
        }
        threadPoolExecutor.execute(() -> {
            Map<String, Integer> notifyResultMap = null;
            try {
                notifyResultMap = tradeTaskService.execNotifyJob(notifyTask);
                log.info("回调通知交易退单({}) result:{}", refundDesc, JSON.toJSONString(notifyResultMap));
            } catch (Exception e) {
                log.error("回调通知交易退单失败({}) teamId:{} orderId:{} uuid:{} result:{}",
                        refundDesc,
                        refundOrder != null ? refundOrder.getTeamId() : notifyTask.getTeamId(),
                        refundOrder != null ? refundOrder.getOrderId() : null,
                        notifyTask.getUuid(),
                        JSON.toJSONString(notifyResultMap), e);
            }
        });
    }

    /**
     * 通用 Redis 锁单量恢复逻辑（供未成团类退单策略显式调用）。
     * 统一复用 {@link TradeRepository#generateRecoveryTeamStockKey(Long, String)} 作为单一 Key 真相源。
     */
    protected void doReverseStock(TeamRefundSuccessBO teamRefundSuccess, String refundDesc) {
        log.info("退单；恢复锁单量 - {} userId:{} activityId:{} teamId:{} orderId:{}",
                refundDesc, teamRefundSuccess.getUserId(), teamRefundSuccess.getActivityId(),
                teamRefundSuccess.getTeamId(), teamRefundSuccess.getOrderId());
        String recoveryTeamStockKey = TradeRepository.generateRecoveryTeamStockKey(
                teamRefundSuccess.getActivityId(), teamRefundSuccess.getTeamId());
        tradeRepository.refund2AddRecovery(recoveryTeamStockKey, teamRefundSuccess.getOrderId());
    }

}
