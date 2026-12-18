package com.sirius.test.service.trade;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sirius.common.enums.GroupBuyOrderStatus;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import com.sirius.mapper.IGroupBuyOrderDao;
import com.sirius.mapper.IGroupBuyOrderListDao;
import com.sirius.mapper.INotifyTaskDao;
import com.sirius.model.bo.GroupBuyTeamBO;
import com.sirius.model.bo.NotifyConfigBO;
import com.sirius.model.bo.NotifyTaskBO;
import com.sirius.model.bo.TradeRefundBO;
import com.sirius.model.bo.TradeRefundOrderBO;
import com.sirius.model.bo.TradeRefundResultBO;
import com.sirius.model.dto.request.SettlementMarketPayOrderRequestDTO;
import com.sirius.model.enums.NotifyType;
import com.sirius.model.enums.RefundType;
import com.sirius.model.enums.TaskNotifyCategory;
import com.sirius.model.enums.TradeOrderStatus;
import com.sirius.model.po.GroupBuyOrder;
import com.sirius.model.po.GroupBuyOrderList;
import com.sirius.model.po.NotifyTask;
import com.sirius.repository.TradeRepository;
import com.sirius.service.trade.ITradeTaskService;
import com.sirius.service.trade.impl.TradeRefundServiceImpl;
import com.sirius.service.trade.refund.IRefundOrderStrategy;
import com.sirius.service.trade.refund.impl.Paid2RefundStrategy;
import com.sirius.service.trade.refund.impl.PaidTeam2RefundStrategy;
import com.sirius.service.trade.refund.impl.Unpaid2RefundStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 42 / 2-28 已支付已成团退单 & notify_task 升级 uuid 纯内存回归单元测试（零外部依赖，随 CI 自动执行）。
 */
public class PaidTeamRefundAndNotifyUuidUnitTest {

    private IGroupBuyOrderDao groupBuyOrderDao;
    private IGroupBuyOrderListDao groupBuyOrderListDao;
    private INotifyTaskDao notifyTaskDao;
    private ITradeTaskService tradeTaskService;
    private ThreadPoolExecutor threadPoolExecutor;
    private TradeRepository realTradeRepository;
    private TradeRefundServiceImpl tradeRefundService;

    @BeforeEach
    public void setUp() {
        groupBuyOrderDao = Mockito.mock(IGroupBuyOrderDao.class);
        groupBuyOrderListDao = Mockito.mock(IGroupBuyOrderListDao.class);
        notifyTaskDao = Mockito.mock(INotifyTaskDao.class);
        tradeTaskService = Mockito.mock(ITradeTaskService.class);
        threadPoolExecutor = Mockito.mock(ThreadPoolExecutor.class);

        doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(0);
            runnable.run();
            return null;
        }).when(threadPoolExecutor).execute(any(Runnable.class));

        realTradeRepository = new TradeRepository();
        ReflectionTestUtils.setField(realTradeRepository, "groupBuyOrderDao", groupBuyOrderDao);
        ReflectionTestUtils.setField(realTradeRepository, "groupBuyOrderListDao", groupBuyOrderListDao);
        ReflectionTestUtils.setField(realTradeRepository, "notifyTaskDao", notifyTaskDao);
        ReflectionTestUtils.setField(realTradeRepository, "topicTeamSuccess", "topic.team_success");
        ReflectionTestUtils.setField(realTradeRepository, "topicTeamRefund", "topic.team_refund");

        Unpaid2RefundStrategy unpaidStrategy = new Unpaid2RefundStrategy();
        ReflectionTestUtils.setField(unpaidStrategy, "tradeRepository", realTradeRepository);
        ReflectionTestUtils.setField(unpaidStrategy, "tradeTaskService", tradeTaskService);
        ReflectionTestUtils.setField(unpaidStrategy, "threadPoolExecutor", threadPoolExecutor);

        Paid2RefundStrategy paidStrategy = new Paid2RefundStrategy();
        ReflectionTestUtils.setField(paidStrategy, "tradeRepository", realTradeRepository);
        ReflectionTestUtils.setField(paidStrategy, "tradeTaskService", tradeTaskService);
        ReflectionTestUtils.setField(paidStrategy, "threadPoolExecutor", threadPoolExecutor);

        PaidTeam2RefundStrategy paidTeamStrategy = new PaidTeam2RefundStrategy();
        ReflectionTestUtils.setField(paidTeamStrategy, "tradeRepository", realTradeRepository);
        ReflectionTestUtils.setField(paidTeamStrategy, "tradeTaskService", tradeTaskService);
        ReflectionTestUtils.setField(paidTeamStrategy, "threadPoolExecutor", threadPoolExecutor);

        Map<String, IRefundOrderStrategy> strategyMap = new HashMap<>();
        strategyMap.put("unpaid2RefundStrategy", unpaidStrategy);
        strategyMap.put("paid2RefundStrategy", paidStrategy);
        strategyMap.put("paidTeam2RefundStrategy", paidTeamStrategy);

        tradeRefundService = new TradeRefundServiceImpl(realTradeRepository, strategyMap);
    }

    @Test
    public void test_groupBuyOrderStatusAndRefundTypeCompleteFailRouting() {
        Assertions.assertEquals(GroupBuyOrderStatus.COMPLETE_FAIL, GroupBuyOrderStatus.valueOf(3));
        Assertions.assertEquals("完成-含退单", GroupBuyOrderStatus.COMPLETE_FAIL.getInfo());

        Assertions.assertEquals(RefundType.PAID_FORMED,
                RefundType.getRefundType(GroupBuyOrderStatus.complete, TradeOrderStatus.COMPLETE));
        Assertions.assertEquals(RefundType.PAID_FORMED,
                RefundType.getRefundType(GroupBuyOrderStatus.COMPLETE_FAIL, TradeOrderStatus.COMPLETE));

        try {
            RefundType.getRefundType(GroupBuyOrderStatus.COMPLETE_FAIL, TradeOrderStatus.CREATE);
            Assertions.fail("COMPLETE_FAIL × CREATE 必须被 E0107 拦截");
        } catch (AppException e) {
            Assertions.assertEquals(ResponseCode.E0107.getCode(), e.getCode());
        }
    }

    @Test
    public void test_paidTeamRefundNonLastOrderTransitionsToCompleteFailAndDispatchesMq() throws Exception {
        GroupBuyOrderList paidOrder = GroupBuyOrderList.builder()
                .userId("xfg04").teamId("15721600").orderId("663374201900")
                .outTradeNo("727869517356").status(TradeOrderStatus.COMPLETE.getCode()).build();
        GroupBuyOrder formedTeam = GroupBuyOrder.builder()
                .teamId("15721600").activityId(100123L).targetCount(3).completeCount(3).lockCount(3)
                .status(GroupBuyOrderStatus.complete.getCode()).notifyType("MQ").build();

        when(groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(any(GroupBuyOrderList.class)))
                .thenReturn(paidOrder);
        when(groupBuyOrderDao.queryGroupBuyTeamByTeamId("15721600")).thenReturn(formedTeam);
        when(groupBuyOrderListDao.paidTeam2Refund(any(GroupBuyOrderList.class))).thenReturn(1);
        when(groupBuyOrderDao.paidTeam2Refund(any(GroupBuyOrder.class))).thenReturn(1);
        when(tradeTaskService.execNotifyJob(any(NotifyTaskBO.class)))
                .thenReturn(Collections.singletonMap("successCount", 1));

        TradeRefundResultBO result = tradeRefundService.refundOrder(TradeRefundBO.builder()
                .userId("xfg04").outTradeNo("727869517356").source("s01").channel("c01").build());

        Assertions.assertEquals(TradeRefundResultBO.Behavior.SUCCESS, result.getBehavior());
        Assertions.assertEquals("663374201900", result.getOrderId());
        Assertions.assertEquals("15721600", result.getTeamId());

        ArgumentCaptor<GroupBuyOrderList> listCaptor = ArgumentCaptor.forClass(GroupBuyOrderList.class);
        ArgumentCaptor<GroupBuyOrder> teamCaptor = ArgumentCaptor.forClass(GroupBuyOrder.class);
        ArgumentCaptor<NotifyTask> taskPoCaptor = ArgumentCaptor.forClass(NotifyTask.class);
        ArgumentCaptor<NotifyTaskBO> taskBoCaptor = ArgumentCaptor.forClass(NotifyTaskBO.class);

        InOrder order = inOrder(groupBuyOrderListDao, groupBuyOrderDao, notifyTaskDao, threadPoolExecutor, tradeTaskService);
        order.verify(groupBuyOrderListDao).paidTeam2Refund(listCaptor.capture());
        order.verify(groupBuyOrderDao).paidTeam2Refund(teamCaptor.capture());
        order.verify(notifyTaskDao).insert(taskPoCaptor.capture());
        order.verify(threadPoolExecutor).execute(any(Runnable.class));
        order.verify(tradeTaskService).execNotifyJob(taskBoCaptor.capture());

        verify(groupBuyOrderDao, never()).paidTeam2RefundFail(any());

        Assertions.assertEquals("xfg04", listCaptor.getValue().getUserId());
        Assertions.assertEquals("663374201900", listCaptor.getValue().getOrderId());
        Assertions.assertEquals(Integer.valueOf(-1), teamCaptor.getValue().getLockCount());
        Assertions.assertEquals(Integer.valueOf(-1), teamCaptor.getValue().getCompleteCount());

        NotifyTask savedTask = taskPoCaptor.getValue();
        Assertions.assertEquals(TaskNotifyCategory.TRADE_PAID_TEAM2REFUND.getCode(), savedTask.getNotifyCategory());
        Assertions.assertEquals(NotifyType.MQ.getCode(), savedTask.getNotifyType());
        Assertions.assertEquals("topic.team_refund", savedTask.getNotifyMQ());
        Assertions.assertEquals("15721600_trade_paid_team2refund_663374201900", savedTask.getUuid());

        JSONObject payload = JSON.parseObject(savedTask.getParameterJson());
        Assertions.assertEquals(RefundType.PAID_FORMED.getCode(), payload.getString("type"));
        Assertions.assertEquals("xfg04", payload.getString("userId"));
        Assertions.assertEquals("663374201900", payload.getString("orderId"));

        NotifyTaskBO dispatched = taskBoCaptor.getValue();
        Assertions.assertEquals(savedTask.getUuid(), dispatched.getUuid());
        Assertions.assertEquals("notify_job_lock_key_15721600_trade_paid_team2refund_663374201900", dispatched.lockKey());
    }

    @Test
    public void test_paidTeamRefundLastOrderTransitionsToFailAndDispatchesMq() throws Exception {
        GroupBuyOrderList lastPaidOrder = GroupBuyOrderList.builder()
                .userId("xfg02").teamId("15721600").orderId("630306594433")
                .outTradeNo("061974054911").status(TradeOrderStatus.COMPLETE.getCode()).build();
        GroupBuyOrder lastRemainingTeam = GroupBuyOrder.builder()
                .teamId("15721600").activityId(100123L).targetCount(3).completeCount(1).lockCount(1)
                .status(GroupBuyOrderStatus.COMPLETE_FAIL.getCode()).notifyType("MQ").build();

        when(groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(any(GroupBuyOrderList.class)))
                .thenReturn(lastPaidOrder);
        when(groupBuyOrderDao.queryGroupBuyTeamByTeamId("15721600")).thenReturn(lastRemainingTeam);
        when(groupBuyOrderListDao.paidTeam2Refund(any(GroupBuyOrderList.class))).thenReturn(1);
        when(groupBuyOrderDao.paidTeam2RefundFail(any(GroupBuyOrder.class))).thenReturn(1);
        when(tradeTaskService.execNotifyJob(any(NotifyTaskBO.class)))
                .thenReturn(Collections.singletonMap("successCount", 1));

        TradeRefundResultBO result = tradeRefundService.refundOrder(TradeRefundBO.builder()
                .userId("xfg02").outTradeNo("061974054911").source("s01").channel("c01").build());

        Assertions.assertEquals(TradeRefundResultBO.Behavior.SUCCESS, result.getBehavior());

        InOrder order = inOrder(groupBuyOrderListDao, groupBuyOrderDao, notifyTaskDao, tradeTaskService);
        order.verify(groupBuyOrderListDao).paidTeam2Refund(any(GroupBuyOrderList.class));
        order.verify(groupBuyOrderDao).paidTeam2RefundFail(any(GroupBuyOrder.class));
        order.verify(notifyTaskDao).insert(any(NotifyTask.class));
        order.verify(tradeTaskService).execNotifyJob(any(NotifyTaskBO.class));

        verify(groupBuyOrderDao, never()).paidTeam2Refund(any());
    }

    @Test
    public void test_paidTeamRefundCasConflictAndInvalidStatusProtection() {
        TradeRefundOrderBO refundOrder = TradeRefundOrderBO.builder()
                .userId("xfg02").teamId("15721600").activityId(100123L).orderId("630306594433").build();

        // 1. 非法目标团状态直接拒绝，不触发任何写表
        try {
            realTradeRepository.paidTeam2Refund(refundOrder, -1, -1, GroupBuyOrderStatus.progress);
            Assertions.fail("非法目标团状态应抛 ILLEGAL_PARAMETER");
        } catch (AppException e) {
            Assertions.assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), e.getCode());
        }
        verify(groupBuyOrderListDao, never()).paidTeam2Refund(any());
        verify(notifyTaskDao, never()).insert(any());

        // 2. 明细 CAS 更新 0 行抛 UPDATE_ZERO，阻断团表与任务写入
        when(groupBuyOrderListDao.paidTeam2Refund(any())).thenReturn(0);
        try {
            realTradeRepository.paidTeam2Refund(refundOrder, -1, -1, GroupBuyOrderStatus.COMPLETE_FAIL);
            Assertions.fail("明细 CAS 冲突应抛 UPDATE_ZERO");
        } catch (AppException e) {
            Assertions.assertEquals(ResponseCode.UPDATE_ZERO.getCode(), e.getCode());
        }
        verify(groupBuyOrderDao, never()).paidTeam2Refund(any());
        verify(notifyTaskDao, never()).insert(any());

        // 3. 并发临界态：两人同退导致非末笔 SQL（complete_count > 1）返回 0 行，抛 UPDATE_ZERO 阻断任务写入
        when(groupBuyOrderListDao.paidTeam2Refund(any())).thenReturn(1);
        when(groupBuyOrderDao.paidTeam2Refund(any())).thenReturn(0);
        try {
            realTradeRepository.paidTeam2Refund(refundOrder, -1, -1, GroupBuyOrderStatus.COMPLETE_FAIL);
            Assertions.fail("团表非末笔并发冲突应抛 UPDATE_ZERO");
        } catch (AppException e) {
            Assertions.assertEquals(ResponseCode.UPDATE_ZERO.getCode(), e.getCode());
        }
        verify(notifyTaskDao, never()).insert(any());

        // 4. 末笔 SQL（complete_count = 1）返回 0 行，抛 UPDATE_ZERO 阻断任务写入
        when(groupBuyOrderDao.paidTeam2RefundFail(any())).thenReturn(0);
        try {
            realTradeRepository.paidTeam2Refund(refundOrder, -1, -1, GroupBuyOrderStatus.fail);
            Assertions.fail("团表末笔冲突应抛 UPDATE_ZERO");
        } catch (AppException e) {
            Assertions.assertEquals(ResponseCode.UPDATE_ZERO.getCode(), e.getCode());
        }
        verify(notifyTaskDao, never()).insert(any());
    }

    @Test
    public void test_paidTeamRefundAsyncNotifyFailureIsolated() throws Exception {
        GroupBuyOrderList paidOrder = GroupBuyOrderList.builder()
                .userId("xfg01").teamId("15721600").orderId("146024339576")
                .status(TradeOrderStatus.COMPLETE.getCode()).build();
        GroupBuyOrder team = GroupBuyOrder.builder()
                .teamId("15721600").activityId(100123L).targetCount(3).completeCount(2).lockCount(2)
                .status(GroupBuyOrderStatus.COMPLETE_FAIL.getCode()).notifyType("MQ").build();

        when(groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(any())).thenReturn(paidOrder);
        when(groupBuyOrderDao.queryGroupBuyTeamByTeamId("15721600")).thenReturn(team);
        when(groupBuyOrderListDao.paidTeam2Refund(any())).thenReturn(1);
        when(groupBuyOrderDao.paidTeam2Refund(any())).thenReturn(1);
        when(tradeTaskService.execNotifyJob(any(NotifyTaskBO.class)))
                .thenThrow(new RuntimeException("MQ broker unavailable"));

        TradeRefundResultBO result = tradeRefundService.refundOrder(TradeRefundBO.builder()
                .userId("xfg01").outTradeNo("441842218120").build());

        Assertions.assertEquals(TradeRefundResultBO.Behavior.SUCCESS, result.getBehavior());
        verify(notifyTaskDao, times(1)).insert(any(NotifyTask.class));
        verify(tradeTaskService, times(1)).execNotifyJob(any(NotifyTaskBO.class));
    }

    @Test
    public void test_unpaidRefundWritesNotifyTaskWithCorrectTypeAndAsyncDispatches() throws Exception {
        GroupBuyOrderList unpaidOrder = GroupBuyOrderList.builder()
                .userId("xfg03").teamId("29487599").orderId("069645854815")
                .outTradeNo("769515763172").status(TradeOrderStatus.CREATE.getCode()).build();
        GroupBuyOrder progressTeam = GroupBuyOrder.builder()
                .teamId("29487599").activityId(100123L).targetCount(3).completeCount(0).lockCount(2)
                .status(GroupBuyOrderStatus.progress.getCode()).notifyType("MQ").build();

        when(groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(any())).thenReturn(unpaidOrder);
        when(groupBuyOrderDao.queryGroupBuyTeamByTeamId("29487599")).thenReturn(progressTeam);
        when(groupBuyOrderListDao.unpaid2Refund(any())).thenReturn(1);
        when(groupBuyOrderDao.unpaid2Refund(any())).thenReturn(1);
        when(tradeTaskService.execNotifyJob(any(NotifyTaskBO.class)))
                .thenReturn(Collections.singletonMap("successCount", 1));

        TradeRefundResultBO result = tradeRefundService.refundOrder(TradeRefundBO.builder()
                .userId("xfg03").outTradeNo("769515763172").build());

        Assertions.assertEquals(TradeRefundResultBO.Behavior.SUCCESS, result.getBehavior());

        ArgumentCaptor<NotifyTask> poCaptor = ArgumentCaptor.forClass(NotifyTask.class);
        ArgumentCaptor<NotifyTaskBO> boCaptor = ArgumentCaptor.forClass(NotifyTaskBO.class);
        InOrder order = inOrder(groupBuyOrderListDao, groupBuyOrderDao, notifyTaskDao, threadPoolExecutor, tradeTaskService);
        order.verify(groupBuyOrderListDao).unpaid2Refund(any());
        order.verify(groupBuyOrderDao).unpaid2Refund(any());
        order.verify(notifyTaskDao).insert(poCaptor.capture());
        order.verify(threadPoolExecutor).execute(any(Runnable.class));
        order.verify(tradeTaskService).execNotifyJob(boCaptor.capture());

        NotifyTask savedTask = poCaptor.getValue();
        Assertions.assertEquals(TaskNotifyCategory.TRADE_UNPAID2REFUND.getCode(), savedTask.getNotifyCategory());
        Assertions.assertEquals("29487599_trade_unpaid2refund_069645854815", savedTask.getUuid());
        JSONObject payload = JSON.parseObject(savedTask.getParameterJson());
        Assertions.assertEquals(RefundType.UNPAID_UNLOCK.getCode(), payload.getString("type"),
                "未支付退单 MQ 消息 type 必须是 unpaid_unlock（严禁回归参考分支 paid_formed 误写）");
        Assertions.assertEquals(savedTask.getUuid(), boCaptor.getValue().getUuid());
    }

    @Test
    public void test_notifyTaskUuidLockKeySettlementInsertAndExactUuidStatusUpdate() {
        // 1. lockKey 优先使用 uuid，空 uuid 安全回退 teamId
        NotifyTaskBO withUuid = NotifyTaskBO.builder().teamId("t1").uuid("t1_trade_paid_team2refund_o1").build();
        NotifyTaskBO withoutUuid = NotifyTaskBO.builder().teamId("t1").uuid("  ").build();
        Assertions.assertEquals("notify_job_lock_key_t1_trade_paid_team2refund_o1", withUuid.lockKey());
        Assertions.assertEquals("notify_job_lock_key_t1", withoutUuid.lockKey());

        // 2. 成团结算写入 notify_category = trade_settlement 与唯一 uuid
        when(groupBuyOrderListDao.updateOrderListStatus2COMPLETE(any())).thenReturn(1);
        when(groupBuyOrderDao.updateAddCompleteCount("t1")).thenReturn(1);
        when(groupBuyOrderDao.updateOrderStatus2COMPLETE("t1")).thenReturn(1);
        when(groupBuyOrderListDao.queryGroupBuyCompleteOrderOutTradeNoListByTeamId("t1"))
                .thenReturn(Arrays.asList("out1", "out2"));

        GroupBuyTeamBO team = GroupBuyTeamBO.builder()
                .teamId("t1").activityId(100123L).targetCount(2).completeCount(1)
                .notifyConfig(NotifyConfigBO.builder().notifyType(NotifyType.MQ).notifyMQ("topic.team_success").build())
                .build();
        SettlementMarketPayOrderRequestDTO req = new SettlementMarketPayOrderRequestDTO();
        req.setOutTradeNo("out2");
        req.setOutTradeTime(new Date());

        Assertions.assertTrue(realTradeRepository.settlementMarketPayOrder("xfg01", team, req));

        ArgumentCaptor<NotifyTask> settlementTaskCaptor = ArgumentCaptor.forClass(NotifyTask.class);
        verify(notifyTaskDao).insert(settlementTaskCaptor.capture());
        Assertions.assertEquals(TaskNotifyCategory.TRADE_SETTLEMENT.getCode(),
                settlementTaskCaptor.getValue().getNotifyCategory());
        Assertions.assertEquals("t1_trade_settlement_out2", settlementTaskCaptor.getValue().getUuid());

        // 3. 查询结果映射 uuid，状态回写透传 (teamId, uuid)
        when(notifyTaskDao.queryUnExecutedNotifyTaskList()).thenReturn(Collections.singletonList(
                NotifyTask.builder()
                        .teamId("t1")
                        .notifyCategory(TaskNotifyCategory.TRADE_PAID_TEAM2REFUND.getCode())
                        .notifyType(NotifyType.MQ.getCode())
                        .notifyMQ("topic.team_refund")
                        .notifyCount(0)
                        .uuid("t1_trade_paid_team2refund_o1")
                        .build()));
        List<NotifyTaskBO> loaded = realTradeRepository.queryUnExecutedNotifyTaskList();
        Assertions.assertEquals(1, loaded.size());
        Assertions.assertEquals("t1_trade_paid_team2refund_o1", loaded.get(0).getUuid());
        Assertions.assertEquals(TaskNotifyCategory.TRADE_PAID_TEAM2REFUND.getCode(), loaded.get(0).getNotifyCategory());

        when(notifyTaskDao.updateNotifyTaskStatusSuccess(any(NotifyTask.class))).thenReturn(1);
        when(notifyTaskDao.updateNotifyTaskStatusRetry(any(NotifyTask.class))).thenReturn(1);
        when(notifyTaskDao.updateNotifyTaskStatusError(any(NotifyTask.class))).thenReturn(1);

        realTradeRepository.updateNotifyTaskStatusSuccess(withUuid);
        realTradeRepository.updateNotifyTaskStatusRetry(withUuid);
        realTradeRepository.updateNotifyTaskStatusError(withUuid);

        ArgumentCaptor<NotifyTask> successCaptor = ArgumentCaptor.forClass(NotifyTask.class);
        ArgumentCaptor<NotifyTask> retryCaptor = ArgumentCaptor.forClass(NotifyTask.class);
        ArgumentCaptor<NotifyTask> errorCaptor = ArgumentCaptor.forClass(NotifyTask.class);
        verify(notifyTaskDao).updateNotifyTaskStatusSuccess(successCaptor.capture());
        verify(notifyTaskDao).updateNotifyTaskStatusRetry(retryCaptor.capture());
        verify(notifyTaskDao).updateNotifyTaskStatusError(errorCaptor.capture());

        for (NotifyTask updated : Arrays.asList(successCaptor.getValue(), retryCaptor.getValue(), errorCaptor.getValue())) {
            Assertions.assertEquals("t1", updated.getTeamId());
            Assertions.assertEquals("t1_trade_paid_team2refund_o1", updated.getUuid());
        }
    }

    @Test
    public void test_mapperXmlContractsForPaidTeamRefundAndNotifyTaskUuid() throws Exception {
        Method paidTeamMethod = TradeRepository.class.getMethod(
                "paidTeam2Refund", TradeRefundOrderBO.class, int.class, int.class, GroupBuyOrderStatus.class);
        Assertions.assertNotNull(paidTeamMethod.getAnnotation(Transactional.class),
                "TradeRepository.paidTeam2Refund 必须标记 @Transactional");

        Map<String, String> orderListSqls = parseMapperSqls("mybatis/mapper/group_buy_order_list_mapper.xml");
        Map<String, String> orderSqls = parseMapperSqls("mybatis/mapper/group_buy_order_mapper.xml");
        Map<String, String> notifySqls = parseMapperSqls("mybatis/mapper/nofify_task_mapper.xml");

        String listSql = normalizeSql(orderListSqls.get("paidTeam2Refund"));
        Assertions.assertNotNull(listSql);
        Assertions.assertTrue(listSql.toLowerCase().contains("set status = 2"));
        Assertions.assertTrue(listSql.contains("user_id = #{userId}"));
        Assertions.assertTrue(listSql.contains("order_id = #{orderId}"));
        Assertions.assertTrue(listSql.toLowerCase().contains("status = 1"));

        String teamRefundSql = normalizeSql(orderSqls.get("paidTeam2Refund"));
        Assertions.assertNotNull(teamRefundSql);
        Assertions.assertTrue(teamRefundSql.toLowerCase().contains("status = 3"));
        Assertions.assertTrue(teamRefundSql.toLowerCase().contains("(status = 1 or status = 3)"));
        Assertions.assertTrue(teamRefundSql.toLowerCase().contains("complete_count > 1"));
        Assertions.assertTrue(teamRefundSql.contains("lock_count + #{lockCount} >= 0"),
                "团表 paidTeam2Refund 必须带 lock_count 防负守卫");

        String teamFailSql = normalizeSql(orderSqls.get("paidTeam2RefundFail"));
        Assertions.assertNotNull(teamFailSql);
        Assertions.assertTrue(teamFailSql.toLowerCase().contains("status = 2"));
        Assertions.assertTrue(teamFailSql.toLowerCase().contains("(status = 1 or status = 3)"));
        Assertions.assertTrue(teamFailSql.toLowerCase().contains("complete_count = 1"));
        Assertions.assertTrue(teamFailSql.contains("lock_count + #{lockCount} >= 0"),
                "团表 paidTeam2RefundFail 必须带 lock_count 防负守卫");

        String insertNotify = normalizeSql(notifySqls.get("insert"));
        Assertions.assertNotNull(insertNotify);
        Assertions.assertTrue(insertNotify.contains("notify_category"));
        Assertions.assertTrue(insertNotify.contains("#{notifyCategory}"));
        Assertions.assertTrue(insertNotify.contains("uuid"));
        Assertions.assertTrue(insertNotify.contains("#{uuid}"));

        for (String selectId : new String[]{"queryUnExecutedNotifyTaskList", "queryUnExecutedNotifyTaskByTeamId"}) {
            String sql = normalizeSql(notifySqls.get(selectId));
            Assertions.assertNotNull(sql);
            Assertions.assertTrue(sql.contains("notify_category"), selectId + " 必须查出 notify_category");
            Assertions.assertTrue(sql.contains("uuid"), selectId + " 必须查出 uuid，避免 lockKey 退化为 null");
        }

        for (String updateId : new String[]{
                "updateNotifyTaskStatusSuccess", "updateNotifyTaskStatusRetry", "updateNotifyTaskStatusError"}) {
            String sql = normalizeSql(notifySqls.get(updateId));
            Assertions.assertNotNull(sql);
            Assertions.assertTrue(sql.contains("team_id = #{teamId}"), updateId + " 必须带 team_id");
            Assertions.assertTrue(sql.contains("uuid = #{uuid}"), updateId + " 必须带 uuid 防止同团多任务误更新");
            Assertions.assertTrue(sql.toLowerCase().contains("notify_status in (0, 2)"),
                    updateId + " 必须保留 notify_status in (0, 2) 状态守卫");
        }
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
