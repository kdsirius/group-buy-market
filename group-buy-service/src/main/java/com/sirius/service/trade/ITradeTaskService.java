package com.sirius.service.trade;

import com.sirius.model.bo.NotifyTaskBO;

import java.util.Map;

/**
 * 拼团交易通知任务（HTTP / MQ）公共执行服务接口。
 * 供正向成团结算、逆向退单策略以及定时补偿任务统一复用。
 */
public interface ITradeTaskService {

    /**
     * 执行所有未完成的通知任务（定时补偿任务入口）。
     *
     * @return 执行统计（waitCount / successCount / retryCount / errorCount）
     */
    Map<String, Integer> execNotifyJob() throws Exception;

    /**
     * 按拼团组队 ID 执行未完成的通知任务。
     *
     * @param teamId 拼团组队 ID
     * @return 执行统计
     */
    Map<String, Integer> execNotifyJob(String teamId) throws Exception;

    /**
     * 直接执行指定的通知任务快照（本地事务提交后即时异步派发入口）。
     *
     * @param notifyTask 通知任务快照
     * @return 执行统计
     */
    Map<String, Integer> execNotifyJob(NotifyTaskBO notifyTask) throws Exception;

}
