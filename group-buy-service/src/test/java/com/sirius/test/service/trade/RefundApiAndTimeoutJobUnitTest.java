package com.sirius.test.service.trade;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sirius.client.redis.IRedisService;
import com.sirius.common.Constants;
import com.sirius.common.enums.GroupBuyOrderStatus;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import com.sirius.controller.MarketTradeController;
import com.sirius.job.TimeoutRefundJob;
import com.sirius.mapper.IGroupBuyOrderDao;
import com.sirius.mapper.IGroupBuyOrderListDao;
import com.sirius.mapper.INotifyTaskDao;
import com.sirius.model.bo.NotifyTaskBO;
import com.sirius.model.bo.TeamRefundSuccessBO;
import com.sirius.model.bo.TradeRefundBO;
import com.sirius.model.bo.TradeRefundResultBO;
import com.sirius.model.bo.UserGroupBuyOrderDetailBO;
import com.sirius.model.dto.request.RefundMarketPayOrderRequestDTO;
import com.sirius.model.dto.response.RefundMarketPayOrderResponseDTO;
import com.sirius.model.dto.response.Response;
import com.sirius.model.enums.RefundType;
import com.sirius.model.enums.TradeOrderStatus;
import com.sirius.model.po.GroupBuyOrder;
import com.sirius.model.po.GroupBuyOrderList;
import com.sirius.model.po.NotifyTask;
import com.sirius.repository.TradeRepository;
import com.sirius.service.trade.ITradeRefundService;
import com.sirius.service.trade.ITradeTaskService;
import com.sirius.service.trade.impl.TradeRefundServiceImpl;
import com.sirius.service.trade.refund.IRefundOrderStrategy;
import com.sirius.service.trade.refund.impl.Paid2RefundStrategy;
import com.sirius.service.trade.refund.impl.PaidTeam2RefundStrategy;
import com.sirius.service.trade.refund.impl.Unpaid2RefundStrategy;
import com.sirius.wrench.ratelimiter.annotation.RateLimiterAccessInterceptor;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.redisson.api.RLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 45 / 2-31 退单 HTTP 接口、outTradeNo 载荷补齐与超时未支付扫描 Job 纯内存回归单元测试。
 */
public class RefundApiAndTimeoutJobUnitTest {

    @Test
    public void test_refundHttpEndpointSuccessAndRepeatSemantics() throws Exception {
        ITradeRefundService mockRefundService = Mockito.mock(ITradeRefundService.class);
        MarketTradeController controller = new MarketTradeController();
        ReflectionTestUtils.setField(controller, "tradeRefundService", mockRefundService);

        when(mockRefundService.refundOrder(any(TradeRefundBO.class)))
                .thenReturn(TradeRefundResultBO.builder()
                        .userId("xfg02")
                        .orderId("630306594433")
                        .teamId("15721600")
                        .behavior(TradeRefundResultBO.Behavior.SUCCESS)
                        .build())
                .thenReturn(TradeRefundResultBO.builder()
                        .userId("xfg02")
                        .orderId("630306594433")
                        .teamId("15721600")
                        .behavior(TradeRefundResultBO.Behavior.REPEAT)
                        .build());

        RefundMarketPayOrderRequestDTO req = RefundMarketPayOrderRequestDTO.builder()
                .userId("xfg02")
                .outTradeNo("061974054911")
                .source("s01")
                .channel("c01")
                .build();

        Response<RefundMarketPayOrderResponseDTO> first = controller.refundMarketPayOrder(req);
        Assertions.assertEquals(ResponseCode.SUCCESS.getCode(), first.getCode());
        Assertions.assertNotNull(first.getData());
        Assertions.assertEquals("xfg02", first.getData().getUserId());
        Assertions.assertEquals("630306594433", first.getData().getOrderId());
        Assertions.assertEquals("15721600", first.getData().getTeamId());
        Assertions.assertEquals("success", first.getData().getCode());
        Assertions.assertEquals("成功", first.getData().getInfo());

        Response<RefundMarketPayOrderResponseDTO> second = controller.refundMarketPayOrder(req);
        Assertions.assertEquals(ResponseCode.SUCCESS.getCode(), second.getCode());
        Assertions.assertNotNull(second.getData());
        Assertions.assertEquals("repeat", second.getData().getCode());
        Assertions.assertEquals("重复", second.getData().getInfo());

        ArgumentCaptor<TradeRefundBO> boCaptor = ArgumentCaptor.forClass(TradeRefundBO.class);
        verify(mockRefundService, times(2)).refundOrder(boCaptor.capture());
        TradeRefundBO captured = boCaptor.getAllValues().get(0);
        Assertions.assertEquals("xfg02", captured.getUserId());
        Assertions.assertEquals("061974054911", captured.getOutTradeNo());
        Assertions.assertEquals("s01", captured.getSource());
        Assertions.assertEquals("c01", captured.getChannel());
    }

    @Test
    public void test_refundHttpValidationErrorMappingAndContract() throws Exception {
        ITradeRefundService mockRefundService = Mockito.mock(ITradeRefundService.class);
        MarketTradeController controller = new MarketTradeController();
        ReflectionTestUtils.setField(controller, "tradeRefundService", mockRefundService);

        // 1. 空请求体或任一必填字段为空直接拦截，绝不触达服务层
        RefundMarketPayOrderRequestDTO[] invalidRequests = {
                null,
                RefundMarketPayOrderRequestDTO.builder().userId(" ").outTradeNo("o1").source("s01").channel("c01").build(),
                RefundMarketPayOrderRequestDTO.builder().userId("u1").outTradeNo("").source("s01").channel("c01").build(),
                RefundMarketPayOrderRequestDTO.builder().userId("u1").outTradeNo("o1").source(null).channel("c01").build(),
                RefundMarketPayOrderRequestDTO.builder().userId("u1").outTradeNo("o1").source("s01").channel(" ").build()
        };
        for (RefundMarketPayOrderRequestDTO bad : invalidRequests) {
            Response<RefundMarketPayOrderResponseDTO> resp = controller.refundMarketPayOrder(bad);
            Assertions.assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), resp.getCode());
            Assertions.assertNull(resp.getData());
        }
        verifyNoInteractions(mockRefundService);

        // 2. AppException 原样透传业务错误码；未知异常统一兜底为 UN_ERROR
        RefundMarketPayOrderRequestDTO validReq = RefundMarketPayOrderRequestDTO.builder()
                .userId("xfg02").outTradeNo("061974054911").source("s01").channel("c01").build();

        for (ResponseCode code : new ResponseCode[]{ResponseCode.E0104, ResponseCode.E0107, ResponseCode.UPDATE_ZERO}) {
            when(mockRefundService.refundOrder(any(TradeRefundBO.class))).thenThrow(new AppException(code));
            Response<RefundMarketPayOrderResponseDTO> errResp = controller.refundMarketPayOrder(validReq);
            Assertions.assertEquals(code.getCode(), errResp.getCode());
            Assertions.assertEquals(code.getInfo(), errResp.getInfo());
            Assertions.assertNull(errResp.getData());
        }

        when(mockRefundService.refundOrder(any(TradeRefundBO.class)))
                .thenThrow(new RuntimeException("unexpected db error"));
        Response<RefundMarketPayOrderResponseDTO> unknownResp = controller.refundMarketPayOrder(validReq);
        Assertions.assertEquals(ResponseCode.UN_ERROR.getCode(), unknownResp.getCode());
        Assertions.assertNull(unknownResp.getData());

        // 3. HTTP 路径与限流注解契约核对
        RequestMapping classMapping = MarketTradeController.class.getAnnotation(RequestMapping.class);
        Assertions.assertNotNull(classMapping);
        Assertions.assertEquals("/api/v1/gbm/trade/", classMapping.value()[0]);

        Method refundMethod = MarketTradeController.class.getDeclaredMethod(
                "refundMarketPayOrder", RefundMarketPayOrderRequestDTO.class);
        PostMapping postMapping = refundMethod.getAnnotation(PostMapping.class);
        Assertions.assertNotNull(postMapping);
        Assertions.assertEquals("refund_market_pay_order", postMapping.value()[0]);
        Assertions.assertNull(refundMethod.getAnnotation(RateLimiterAccessInterceptor.class),
                "服务端写交易退单接口不应挂载 C 端 1 QPS 黑名单限流注解");
    }

    @Test
    public void test_refundMqPayloadCarriesOutTradeNoAcrossAllStrategiesAndCompatibleDeserialize() throws Exception {
        IGroupBuyOrderDao groupBuyOrderDao = Mockito.mock(IGroupBuyOrderDao.class);
        IGroupBuyOrderListDao groupBuyOrderListDao = Mockito.mock(IGroupBuyOrderListDao.class);
        INotifyTaskDao notifyTaskDao = Mockito.mock(INotifyTaskDao.class);
        ITradeTaskService tradeTaskService = Mockito.mock(ITradeTaskService.class);
        ThreadPoolExecutor threadPoolExecutor = Mockito.mock(ThreadPoolExecutor.class);

        doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(0)).run();
            return null;
        }).when(threadPoolExecutor).execute(any(Runnable.class));

        TradeRepository realRepo = new TradeRepository();
        ReflectionTestUtils.setField(realRepo, "groupBuyOrderDao", groupBuyOrderDao);
        ReflectionTestUtils.setField(realRepo, "groupBuyOrderListDao", groupBuyOrderListDao);
        ReflectionTestUtils.setField(realRepo, "notifyTaskDao", notifyTaskDao);
        ReflectionTestUtils.setField(realRepo, "topicTeamRefund", "topic.team_refund");

        Unpaid2RefundStrategy unpaidStrategy = new Unpaid2RefundStrategy();
        Paid2RefundStrategy paidStrategy = new Paid2RefundStrategy();
        PaidTeam2RefundStrategy paidTeamStrategy = new PaidTeam2RefundStrategy();
        for (Object strategy : Arrays.asList(unpaidStrategy, paidStrategy, paidTeamStrategy)) {
            ReflectionTestUtils.setField(strategy, "tradeRepository", realRepo);
            ReflectionTestUtils.setField(strategy, "tradeTaskService", tradeTaskService);
            ReflectionTestUtils.setField(strategy, "threadPoolExecutor", threadPoolExecutor);
        }

        Map<String, IRefundOrderStrategy> strategyMap = new HashMap<>();
        strategyMap.put(RefundType.UNPAID_UNLOCK.getStrategy(), unpaidStrategy);
        strategyMap.put(RefundType.PAID_UNFORMED.getStrategy(), paidStrategy);
        strategyMap.put(RefundType.PAID_FORMED.getStrategy(), paidTeamStrategy);

        TradeRefundServiceImpl refundService = new TradeRefundServiceImpl(realRepo, strategyMap);

        when(groupBuyOrderListDao.unpaid2Refund(any())).thenReturn(1);
        when(groupBuyOrderDao.unpaid2Refund(any())).thenReturn(1);
        when(groupBuyOrderListDao.paid2Refund(any())).thenReturn(1);
        when(groupBuyOrderDao.paid2Refund(any())).thenReturn(1);
        when(groupBuyOrderListDao.paidTeam2Refund(any())).thenReturn(1);
        when(groupBuyOrderDao.paidTeam2Refund(any())).thenReturn(1);
        when(tradeTaskService.execNotifyJob(any(NotifyTaskBO.class)))
                .thenReturn(Collections.singletonMap("successCount", 1));

        // 依次跑完三类退单策略，验证所有退单 MQ 载荷均携带 outTradeNo
        String[] outTradeNos = {"out_unpaid_001", "out_paid_002", "out_formed_003"};
        int[] orderStatuses = {
                TradeOrderStatus.CREATE.getCode(),
                TradeOrderStatus.COMPLETE.getCode(),
                TradeOrderStatus.COMPLETE.getCode()
        };
        int[] teamStatuses = {
                GroupBuyOrderStatus.progress.getCode(),
                GroupBuyOrderStatus.progress.getCode(),
                GroupBuyOrderStatus.complete.getCode()
        };
        String[] expectedTypes = {
                RefundType.UNPAID_UNLOCK.getCode(),
                RefundType.PAID_UNFORMED.getCode(),
                RefundType.PAID_FORMED.getCode()
        };

        for (int i = 0; i < 3; i++) {
            String teamId = "team_00" + (i + 1);
            String orderId = "ord_00" + (i + 1);
            when(groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(any())).thenReturn(
                    GroupBuyOrderList.builder()
                            .userId("u0" + (i + 1))
                            .teamId(teamId)
                            .orderId(orderId)
                            .outTradeNo(outTradeNos[i])
                            .status(orderStatuses[i])
                            .build());
            when(groupBuyOrderDao.queryGroupBuyTeamByTeamId(teamId)).thenReturn(
                    GroupBuyOrder.builder()
                            .teamId(teamId)
                            .activityId(100123L)
                            .targetCount(3)
                            .completeCount(3)
                            .lockCount(3)
                            .status(teamStatuses[i])
                            .notifyType("MQ")
                            .build());

            refundService.refundOrder(TradeRefundBO.builder()
                    .userId("u0" + (i + 1))
                    .outTradeNo(outTradeNos[i])
                    .source("s01")
                    .channel("c01")
                    .build());
        }

        ArgumentCaptor<NotifyTask> taskCaptor = ArgumentCaptor.forClass(NotifyTask.class);
        verify(notifyTaskDao, times(3)).insert(taskCaptor.capture());

        List<NotifyTask> savedTasks = taskCaptor.getAllValues();
        for (int i = 0; i < 3; i++) {
            JSONObject payload = JSON.parseObject(savedTasks.get(i).getParameterJson());
            Assertions.assertEquals(expectedTypes[i], payload.getString("type"));
            Assertions.assertEquals(outTradeNos[i], payload.getString("outTradeNo"),
                    "退单 MQ 载荷必须携带 outTradeNo 供商城侧按外部单号触发退款");

            TeamRefundSuccessBO parsed = JSON.parseObject(savedTasks.get(i).getParameterJson(), TeamRefundSuccessBO.class);
            Assertions.assertEquals(outTradeNos[i], parsed.getOutTradeNo());
        }

        // 向后兼容历史旧消息（不含 outTradeNo 字段）
        TeamRefundSuccessBO legacy = JSON.parseObject(
                "{\"type\":\"unpaid_unlock\",\"userId\":\"u1\",\"teamId\":\"t1\",\"activityId\":100123,\"orderId\":\"o1\"}",
                TeamRefundSuccessBO.class);
        Assertions.assertEquals("unpaid_unlock", legacy.getType());
        Assertions.assertNull(legacy.getOutTradeNo());
    }

    @Test
    public void test_queryTimeoutUnpaidOrderListRepositoryAssemblyAndGuards() {
        IGroupBuyOrderDao groupBuyOrderDao = Mockito.mock(IGroupBuyOrderDao.class);
        IGroupBuyOrderListDao groupBuyOrderListDao = Mockito.mock(IGroupBuyOrderListDao.class);

        TradeRepository realRepo = new TradeRepository();
        ReflectionTestUtils.setField(realRepo, "groupBuyOrderDao", groupBuyOrderDao);
        ReflectionTestUtils.setField(realRepo, "groupBuyOrderListDao", groupBuyOrderListDao);

        TradeRefundServiceImpl refundService = new TradeRefundServiceImpl(realRepo, Collections.emptyMap());

        // 1. 空明细短路：不触发团表批量查询
        when(groupBuyOrderListDao.queryTimeoutUnpaidOrderList()).thenReturn(Collections.emptyList());
        Assertions.assertTrue(refundService.queryTimeoutUnpaidOrderList().isEmpty());
        verify(groupBuyOrderDao, never()).queryGroupBuyTeamByTeamIds(any());

        // 2. 同团去重 + 孤立缺团跳过 + 字段完整组装
        Date validStart = new Date(System.currentTimeMillis() - 1_800_000L);
        Date validEnd = new Date(System.currentTimeMillis() - 60_000L);

        List<GroupBuyOrderList> rawOrders = Arrays.asList(
                GroupBuyOrderList.builder()
                        .userId("u1").teamId("t_expired_1").outTradeNo("out_1").source("s01").channel("c01").build(),
                GroupBuyOrderList.builder()
                        .userId("u2").teamId("t_expired_1").outTradeNo("out_2").source("s01").channel("c02").build(),
                GroupBuyOrderList.builder()
                        .userId("u3").teamId("t_orphan").outTradeNo("out_3").source("s01").channel("c01").build()
        );
        when(groupBuyOrderListDao.queryTimeoutUnpaidOrderList()).thenReturn(rawOrders);

        Set<String> expectedTeamIds = new HashSet<>(Arrays.asList("t_expired_1", "t_orphan"));
        when(groupBuyOrderDao.queryGroupBuyTeamByTeamIds(expectedTeamIds)).thenReturn(Collections.singletonList(
                GroupBuyOrder.builder()
                        .teamId("t_expired_1")
                        .activityId(100123L)
                        .targetCount(3)
                        .completeCount(0)
                        .lockCount(2)
                        .validStartTime(validStart)
                        .validEndTime(validEnd)
                        .build()));

        List<UserGroupBuyOrderDetailBO> details = refundService.queryTimeoutUnpaidOrderList();
        Assertions.assertEquals(2, details.size(), "孤立缺团明细应被安全跳过");
        verify(groupBuyOrderDao, times(1)).queryGroupBuyTeamByTeamIds(expectedTeamIds);

        UserGroupBuyOrderDetailBO first = details.get(0);
        Assertions.assertEquals("u1", first.getUserId());
        Assertions.assertEquals("t_expired_1", first.getTeamId());
        Assertions.assertEquals(Long.valueOf(100123L), first.getActivityId());
        Assertions.assertEquals(Integer.valueOf(3), first.getTargetCount());
        Assertions.assertEquals(Integer.valueOf(2), first.getLockCount());
        Assertions.assertEquals(validEnd, first.getValidEndTime());
        Assertions.assertEquals("out_1", first.getOutTradeNo());
        Assertions.assertEquals("s01", first.getSource());
        Assertions.assertEquals("c01", first.getChannel());

        Assertions.assertEquals("u2", details.get(1).getUserId());
        Assertions.assertEquals("c02", details.get(1).getChannel());
    }

    @Test
    public void test_timeoutRefundJobLockingWatchdogAndEnabledSwitch() throws Exception {
        ITradeRefundService refundService = Mockito.mock(ITradeRefundService.class);
        IRedisService redisService = Mockito.mock(IRedisService.class);
        RLock lock = Mockito.mock(RLock.class);

        TimeoutRefundJob job = new TimeoutRefundJob();
        ReflectionTestUtils.setField(job, "tradeRefundService", refundService);
        ReflectionTestUtils.setField(job, "redisService", redisService);

        // 1. 开关关闭时直接跳过，不触碰 Redis 也不查 DB
        ReflectionTestUtils.setField(job, "enabled", false);
        job.exec();
        verifyNoInteractions(redisService, refundService);

        // 2. 开启后未抢到锁：不查 DB 且不调用 unlock
        ReflectionTestUtils.setField(job, "enabled", true);
        when(redisService.getLock(Constants.TIMEOUT_REFUND_JOB_LOCK_KEY)).thenReturn(lock);
        when(lock.tryLock(3, 0, TimeUnit.SECONDS)).thenReturn(false);
        when(lock.isLocked()).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(false);

        job.exec();
        verifyNoInteractions(refundService);
        verify(lock, never()).unlock();

        // 3. 抢到锁（看门狗 leaseTime=0）空列表正常释放锁
        when(lock.tryLock(3, 0, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isLocked()).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(refundService.queryTimeoutUnpaidOrderList()).thenReturn(Collections.emptyList());

        job.exec();
        verify(refundService, times(1)).queryTimeoutUnpaidOrderList();
        verify(refundService, never()).refundOrder(any());
        verify(lock, times(1)).unlock();

        // 4. 扫描过程异常时不向外抛穿调度线程且可靠释放锁
        when(refundService.queryTimeoutUnpaidOrderList()).thenThrow(new RuntimeException("DB timeout"));
        Assertions.assertDoesNotThrow(job::exec);
        verify(lock, times(2)).unlock();

        // 5. 校验 @Scheduled 配置占位符与 application.yml 默认项一致
        Method execMethod = TimeoutRefundJob.class.getDeclaredMethod("exec");
        Scheduled scheduled = execMethod.getAnnotation(Scheduled.class);
        Assertions.assertNotNull(scheduled);
        Assertions.assertEquals("${group-buy.job.timeout-refund.cron:0 */5 * * * ?}", scheduled.cron());

        try (InputStream is = getClass().getClassLoader().getResourceAsStream("application.yml")) {
            Assertions.assertNotNull(is, "找不到 application.yml");
            String yaml = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))
                    .lines().collect(Collectors.joining("\n"));
            Assertions.assertTrue(yaml.contains("timeout-refund:"), "application.yml 缺少 timeout-refund 配置");
            Assertions.assertTrue(yaml.contains("enabled: true"));
            Assertions.assertTrue(yaml.contains("cron: \"0 */5 * * * ?\""));
        }
    }

    @Test
    public void test_timeoutRefundJobIsolatesPerOrderFailureAndCountsResults() throws Exception {
        ITradeRefundService refundService = Mockito.mock(ITradeRefundService.class);
        IRedisService redisService = Mockito.mock(IRedisService.class);
        RLock lock = Mockito.mock(RLock.class);

        TimeoutRefundJob job = new TimeoutRefundJob();
        ReflectionTestUtils.setField(job, "tradeRefundService", refundService);
        ReflectionTestUtils.setField(job, "redisService", redisService);

        when(redisService.getLock(Constants.TIMEOUT_REFUND_JOB_LOCK_KEY)).thenReturn(lock);
        when(lock.tryLock(3, 0, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isLocked()).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);

        List<UserGroupBuyOrderDetailBO> batch = Arrays.asList(
                UserGroupBuyOrderDetailBO.builder()
                        .userId("u1").teamId("t1").outTradeNo("out_ok").source("s01").channel("c01").build(),
                UserGroupBuyOrderDetailBO.builder()
                        .userId("u2").teamId("t1").outTradeNo("out_cas_err").source("s01").channel("c01").build(),
                UserGroupBuyOrderDetailBO.builder()
                        .userId("u3").teamId("t2").outTradeNo("out_repeat").source("s02").channel("c02").build()
        );
        when(refundService.queryTimeoutUnpaidOrderList()).thenReturn(batch);

        when(refundService.refundOrder(any(TradeRefundBO.class)))
                .thenReturn(TradeRefundResultBO.builder().behavior(TradeRefundResultBO.Behavior.SUCCESS).build())
                .thenThrow(new AppException(ResponseCode.UPDATE_ZERO))
                .thenReturn(TradeRefundResultBO.builder().behavior(TradeRefundResultBO.Behavior.REPEAT).build());

        Assertions.assertDoesNotThrow(job::exec, "单笔退单失败不得中断整批扫描");

        ArgumentCaptor<TradeRefundBO> captor = ArgumentCaptor.forClass(TradeRefundBO.class);
        verify(refundService, times(3)).refundOrder(captor.capture());

        List<TradeRefundBO> commands = captor.getAllValues();
        Assertions.assertEquals("out_ok", commands.get(0).getOutTradeNo());
        Assertions.assertEquals("out_cas_err", commands.get(1).getOutTradeNo());
        Assertions.assertEquals("out_repeat", commands.get(2).getOutTradeNo());
        Assertions.assertEquals("u3", commands.get(2).getUserId());
        Assertions.assertEquals("s02", commands.get(2).getSource());
        Assertions.assertEquals("c02", commands.get(2).getChannel());

        verify(lock, times(1)).unlock();
    }

    @Test
    public void test_timeoutRefundMapperXmlSqlGuardsContract() throws Exception {
        Map<String, String> orderListSqls = parseMapperSqls("mybatis/mapper/group_buy_order_list_mapper.xml");
        Map<String, String> orderSqls = parseMapperSqls("mybatis/mapper/group_buy_order_mapper.xml");

        String timeoutSql = normalizeSql(orderListSqls.get("queryTimeoutUnpaidOrderList"));
        Assertions.assertNotNull(timeoutSql, "缺少 queryTimeoutUnpaidOrderList SQL");
        String lowerTimeout = timeoutSql.toLowerCase();

        Assertions.assertTrue(lowerTimeout.contains("inner join group_buy_order"),
                "超时扫描必须关联 group_buy_order 按团有效期判定，严禁退化为单表按活动 end_time 判定");
        Assertions.assertTrue(lowerTimeout.contains("l.status = 0"), "必须过滤初始锁定状态 l.status = 0");
        Assertions.assertTrue(lowerTimeout.contains("l.out_trade_time is null"), "必须过滤未支付 l.out_trade_time is null");
        Assertions.assertTrue(lowerTimeout.contains("t.status = 0"), "必须过滤 t.status = 0 防止非进行中团脏数据占满 limit 窗口");
        Assertions.assertTrue(lowerTimeout.contains("now() > t.valid_end_time"), "必须按团有效截止时间 now() > t.valid_end_time 判超时");
        Assertions.assertTrue(lowerTimeout.contains("limit 10"), "必须带 limit 10 批量保护");
        Assertions.assertFalse(lowerTimeout.contains("now() > end_time") || lowerTimeout.contains("now() > l.end_time"),
                "不得使用活动结束时间 end_time 替代团有效期 t.valid_end_time");

        String selectClause = lowerTimeout.substring(0, lowerTimeout.indexOf("from "));
        Assertions.assertEquals(selectClause.indexOf("l.source"), selectClause.lastIndexOf("l.source"),
                "SELECT 列表不应重复查询 source 字段");
        Assertions.assertEquals(selectClause.indexOf("l.channel"), selectClause.lastIndexOf("l.channel"),
                "SELECT 列表不应重复查询 channel 字段");

        String batchTeamSql = normalizeSql(orderSqls.get("queryGroupBuyTeamByTeamIds"));
        Assertions.assertNotNull(batchTeamSql, "缺少 queryGroupBuyTeamByTeamIds SQL");
        String lowerBatch = batchTeamSql.toLowerCase();
        Assertions.assertTrue(lowerBatch.contains("where team_id in"), "必须按 team_id in 批量查团");
        Assertions.assertFalse(lowerBatch.contains("valid_end_time > now()"),
                "逆向查团 SQL 严禁混入 valid_end_time > now()，否则过期拼团将被全部过滤");
        Assertions.assertFalse(lowerBatch.contains("status = 0"),
                "queryGroupBuyTeamByTeamIds 为通用批量查团，不应写死 status = 0");
    }

    private Map<String, String> parseMapperSqls(String resourcePath) throws Exception {
        Map<String, String> sqls = new HashMap<>();
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
            Assertions.assertNotNull(is, "找不到 Mapper XML: " + resourcePath);
            Document doc = factory.newDocumentBuilder().parse(is);
            for (String tag : new String[]{"select", "update", "insert", "delete"}) {
                NodeList nodes = doc.getElementsByTagName(tag);
                for (int i = 0; i < nodes.getLength(); i++) {
                    Element el = (Element) nodes.item(i);
                    sqls.put(el.getAttribute("id"), el.getTextContent());
                }
            }
        }
        return sqls;
    }

    private String normalizeSql(String raw) {
        return raw == null ? null : raw.replaceAll("\\s+", " ").trim();
    }

}
