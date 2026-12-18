package com.sirius.service.trade.impl;

import com.alibaba.fastjson.JSON;
import com.sirius.client.IGroupBuyNotificationClient;
import com.sirius.common.enums.NotifyResult;
import com.sirius.model.bo.NotifyTaskBO;
import com.sirius.repository.TradeRepository;
import com.sirius.service.trade.ITradeTaskService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 拼团交易通知任务（HTTP / MQ）公共服务实现。
 */
@Slf4j
@Service
public class TradeTaskServiceImpl implements ITradeTaskService {

    private static final int MAX_NOTIFY_ATTEMPTS = 5;

    @Resource
    private TradeRepository repository;

    @Resource
    private IGroupBuyNotificationClient notificationClient;

    @Override
    public Map<String, Integer> execNotifyJob() throws Exception {
        log.info("拼团交易-执行回调通知任务");
        List<NotifyTaskBO> tasks = repository.queryUnExecutedNotifyTaskList();
        return executeNotifyTasks(tasks);
    }

    @Override
    public Map<String, Integer> execNotifyJob(String teamId) throws Exception {
        log.info("拼团交易-执行回调通知任务，指定 teamId:{}", teamId);
        List<NotifyTaskBO> tasks = repository.queryUnExecutedNotifyTaskList(teamId);
        return executeNotifyTasks(tasks);
    }

    @Override
    public Map<String, Integer> execNotifyJob(NotifyTaskBO notifyTask) throws Exception {
        if (notifyTask == null) {
            return executeNotifyTasks(Collections.emptyList());
        }
        log.info("拼团交易-执行回调通知任务，指定 teamId:{} notifyTask:{}",
                notifyTask.getTeamId(), JSON.toJSONString(notifyTask));
        return executeNotifyTasks(Collections.singletonList(notifyTask));
    }

    private Map<String, Integer> executeNotifyTasks(List<NotifyTaskBO> tasks) throws Exception {
        List<NotifyTaskBO> safeTasks = (tasks == null) ? Collections.emptyList() : tasks;
        int success = 0;
        int retry = 0;
        int error = 0;

        for (NotifyTaskBO task : safeTasks) {
            if (task == null) {
                continue;
            }
            String response = notificationClient.groupBuyNotify(task);
            if (NotifyResult.SUCCESS.getCode().equals(response)) {
                success += repository.updateNotifyTaskStatusSuccess(task.getTeamId());
            } else if (NotifyResult.ERROR.getCode().equals(response)) {
                int currentCount = task.getNotifyCount() == null ? 0 : task.getNotifyCount();
                // 含本次失败在内累计满 5 次直接转终态 ERROR，避免参考实现 notifyCount > 4 造成的第 6 次才失败偏差
                if (currentCount + 1 >= MAX_NOTIFY_ATTEMPTS) {
                    error += repository.updateNotifyTaskStatusError(task.getTeamId());
                } else {
                    retry += repository.updateNotifyTaskStatusRetry(task.getTeamId());
                }
            }
        }

        Map<String, Integer> result = new HashMap<>();
        result.put("waitCount", safeTasks.size());
        result.put("successCount", success);
        result.put("retryCount", retry);
        result.put("errorCount", error);
        return result;
    }

}
