package com.sirius.test.service.trade;

import com.sirius.client.IGroupBuyNotificationClient;
import com.sirius.client.redis.IRedisService;
import com.sirius.common.Constants;
import com.sirius.common.enums.NotifyResult;
import com.sirius.job.GroupBuyNotifyJob;
import com.sirius.model.bo.GroupBuyTeamBO;
import com.sirius.model.bo.MarketPayOrderBO;
import com.sirius.model.bo.NotifyTaskBO;
import com.sirius.model.dto.request.SettlementMarketPayOrderRequestDTO;
import com.sirius.model.enums.TradeOrderStatus;
import com.sirius.repository.TradeRepository;
import com.sirius.service.market.IMarketService;
import com.sirius.service.trade.ITradeTaskService;
import com.sirius.service.trade.impl.TradeServiceImpl;
import com.sirius.service.trade.impl.TradeTaskServiceImpl;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.redisson.api.RLock;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 41 / 2-27 公共通知任务服务（ITradeTaskService）纯内存单元测试。
 */
public class TradeTaskServiceUnitTest {

    private TradeRepository tradeRepository;
    private IGroupBuyNotificationClient notificationClient;
    private TradeTaskServiceImpl tradeTaskService;

    @BeforeEach
    public void setUp() {
        tradeRepository = Mockito.mock(TradeRepository.class);
        notificationClient = Mockito.mock(IGroupBuyNotificationClient.class);

        tradeTaskService = new TradeTaskServiceImpl();
        ReflectionTestUtils.setField(tradeTaskService, "repository", tradeRepository);
        ReflectionTestUtils.setField(tradeTaskService, "notificationClient", notificationClient);
    }

    @Test
    public void test_execNotifyJobOverloadsAndNullGuard() throws Exception {
        NotifyTaskBO t1 = NotifyTaskBO.builder()
                .teamId("team01").uuid("team01_trade_settlement_o1").notifyCount(0).notifyType("MQ").build();
        NotifyTaskBO t2 = NotifyTaskBO.builder()
                .teamId("team02").uuid("team02_trade_settlement_o2").notifyCount(0).notifyType("HTTP").build();

        when(tradeRepository.queryUnExecutedNotifyTaskList()).thenReturn(Collections.singletonList(t1));
        when(tradeRepository.queryUnExecutedNotifyTaskList("team02")).thenReturn(Collections.singletonList(t2));
        when(notificationClient.groupBuyNotify(any(NotifyTaskBO.class))).thenReturn(NotifyResult.SUCCESS.getCode());
        when(tradeRepository.updateNotifyTaskStatusSuccess(t1)).thenReturn(1);
        when(tradeRepository.updateNotifyTaskStatusSuccess(t2)).thenReturn(1);

        Map<String, Integer> allResult = tradeTaskService.execNotifyJob();
        Assertions.assertEquals(Integer.valueOf(1), allResult.get("waitCount"));
        Assertions.assertEquals(Integer.valueOf(1), allResult.get("successCount"));

        Map<String, Integer> byTeamResult = tradeTaskService.execNotifyJob("team02");
        Assertions.assertEquals(Integer.valueOf(1), byTeamResult.get("waitCount"));
        Assertions.assertEquals(Integer.valueOf(1), byTeamResult.get("successCount"));

        Map<String, Integer> singleResult = tradeTaskService.execNotifyJob(t1);
        Assertions.assertEquals(Integer.valueOf(1), singleResult.get("waitCount"));
        Assertions.assertEquals(Integer.valueOf(1), singleResult.get("successCount"));

        Map<String, Integer> nullResult = tradeTaskService.execNotifyJob((NotifyTaskBO) null);
        Assertions.assertEquals(Integer.valueOf(0), nullResult.get("waitCount"));
        Assertions.assertEquals(Integer.valueOf(0), nullResult.get("successCount"));
        Assertions.assertEquals(Integer.valueOf(0), nullResult.get("retryCount"));
        Assertions.assertEquals(Integer.valueOf(0), nullResult.get("errorCount"));
    }

    @Test
    public void test_execNotifyJobStateTransitionsAndFiveAttemptThreshold() throws Exception {
        NotifyTaskBO okTask = NotifyTaskBO.builder().teamId("t_same").uuid("t_same_u1").notifyCount(0).build();
        NotifyTaskBO retryTask = NotifyTaskBO.builder().teamId("t_same").uuid("t_same_u2").notifyCount(3).build();
        NotifyTaskBO errorTask = NotifyTaskBO.builder().teamId("t_same").uuid("t_same_u3").notifyCount(4).build();
        NotifyTaskBO lockBusyTask = NotifyTaskBO.builder().teamId("t_same").uuid("t_same_u4").notifyCount(1).build();

        when(tradeRepository.queryUnExecutedNotifyTaskList())
                .thenReturn(Arrays.asList(okTask, retryTask, errorTask, lockBusyTask));

        when(notificationClient.groupBuyNotify(okTask)).thenReturn(NotifyResult.SUCCESS.getCode());
        when(notificationClient.groupBuyNotify(retryTask)).thenReturn(NotifyResult.ERROR.getCode());
        when(notificationClient.groupBuyNotify(errorTask)).thenReturn(NotifyResult.ERROR.getCode());
        when(notificationClient.groupBuyNotify(lockBusyTask)).thenReturn(NotifyResult.NULL.getCode());

        when(tradeRepository.updateNotifyTaskStatusSuccess(okTask)).thenReturn(1);
        when(tradeRepository.updateNotifyTaskStatusRetry(retryTask)).thenReturn(1);
        when(tradeRepository.updateNotifyTaskStatusError(errorTask)).thenReturn(1);

        Map<String, Integer> stats = tradeTaskService.execNotifyJob();

        Assertions.assertEquals(Integer.valueOf(4), stats.get("waitCount"));
        Assertions.assertEquals(Integer.valueOf(1), stats.get("successCount"));
        Assertions.assertEquals(Integer.valueOf(1), stats.get("retryCount"));
        Assertions.assertEquals(Integer.valueOf(1), stats.get("errorCount"));

        verify(tradeRepository, times(1)).updateNotifyTaskStatusSuccess(okTask);
        verify(tradeRepository, times(1)).updateNotifyTaskStatusRetry(retryTask);
        verify(tradeRepository, times(1)).updateNotifyTaskStatusError(errorTask);
        verify(tradeRepository, never()).updateNotifyTaskStatusSuccess(lockBusyTask);
        verify(tradeRepository, never()).updateNotifyTaskStatusRetry(lockBusyTask);
        verify(tradeRepository, never()).updateNotifyTaskStatusError(lockBusyTask);
    }

    @Test
    public void test_groupBuyNotifyJobDelegatesToTradeTaskServiceAndReleasesLock() throws Exception {
        ITradeTaskService mockTaskService = Mockito.mock(ITradeTaskService.class);
        IRedisService mockRedisService = Mockito.mock(IRedisService.class);
        RLock mockLock = Mockito.mock(RLock.class);

        GroupBuyNotifyJob job = new GroupBuyNotifyJob();
        ReflectionTestUtils.setField(job, "tradeTaskService", mockTaskService);
        ReflectionTestUtils.setField(job, "redisService", mockRedisService);

        when(mockRedisService.getLock(Constants.GROUP_BUY_NOTIFY_JOB_LOCK_KEY)).thenReturn(mockLock);
        when(mockLock.tryLock(3, 0, TimeUnit.SECONDS)).thenReturn(true);
        when(mockLock.isLocked()).thenReturn(true);
        when(mockLock.isHeldByCurrentThread()).thenReturn(true);
        when(mockTaskService.execNotifyJob()).thenReturn(Collections.singletonMap("successCount", 1));

        job.exec();

        verify(mockTaskService, times(1)).execNotifyJob();
        verify(mockLock, times(1)).unlock();
    }

    @Test
    public void test_groupBuyNotifyJobSkipsWhenLockNotAcquired() throws Exception {
        ITradeTaskService mockTaskService = Mockito.mock(ITradeTaskService.class);
        IRedisService mockRedisService = Mockito.mock(IRedisService.class);
        RLock mockLock = Mockito.mock(RLock.class);

        GroupBuyNotifyJob job = new GroupBuyNotifyJob();
        ReflectionTestUtils.setField(job, "tradeTaskService", mockTaskService);
        ReflectionTestUtils.setField(job, "redisService", mockRedisService);

        when(mockRedisService.getLock(Constants.GROUP_BUY_NOTIFY_JOB_LOCK_KEY)).thenReturn(mockLock);
        when(mockLock.tryLock(3, 0, TimeUnit.SECONDS)).thenReturn(false);

        job.exec();

        verify(mockTaskService, never()).execNotifyJob();
        verify(mockLock, never()).unlock();
    }

    @Test
    public void test_settlementMarketPayOrderDelegatesNotifyToTradeTaskService() throws Exception {
        TradeRepository mockRepo = Mockito.mock(TradeRepository.class);
        ITradeTaskService mockTaskService = Mockito.mock(ITradeTaskService.class);

        TradeServiceImpl tradeService = new TradeServiceImpl();
        ReflectionTestUtils.setField(tradeService, "repository", mockRepo);
        ReflectionTestUtils.setField(tradeService, "marketService", Mockito.mock(IMarketService.class));
        ReflectionTestUtils.setField(tradeService, "tradeTaskService", mockTaskService);

        SettlementMarketPayOrderRequestDTO req = new SettlementMarketPayOrderRequestDTO();
        req.setUserId("xfg02");
        req.setSource("s01");
        req.setChannel("c01");
        req.setOutTradeNo("061974054911");
        req.setOutTradeTime(new Date());

        when(mockRepo.isSCBlackIntercept("s01", "c01")).thenReturn(false);
        when(mockRepo.queryMarketPayOrderByOutTradeNo("xfg02", "061974054911")).thenReturn(
                MarketPayOrderBO.builder().teamId("t_done").orderId("o1").tradeOrderStatus(TradeOrderStatus.CREATE).build());
        when(mockRepo.queryGroupBuyTeamByTeamId("t_done")).thenReturn(
                GroupBuyTeamBO.builder()
                        .teamId("t_done")
                        .activityId(100123L)
                        .validEndTime(new Date(System.currentTimeMillis() + 60_000L))
                        .build());
        when(mockRepo.settlementMarketPayOrder(eq("xfg02"), any(GroupBuyTeamBO.class), eq(req))).thenReturn(true);

        tradeService.settlementMarketPayOrder(req);

        verify(mockTaskService, times(1)).execNotifyJob("t_done");
    }

}
