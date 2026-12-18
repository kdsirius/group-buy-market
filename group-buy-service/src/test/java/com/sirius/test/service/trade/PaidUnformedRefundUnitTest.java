package com.sirius.test.service.trade;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sirius.common.enums.GroupBuyOrderStatus;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import com.sirius.mapper.IGroupBuyOrderDao;
import com.sirius.mapper.IGroupBuyOrderListDao;
import com.sirius.mapper.INotifyTaskDao;
import com.sirius.model.bo.NotifyTaskBO;
import com.sirius.model.bo.TradeRefundBO;
import com.sirius.model.bo.TradeRefundOrderBO;
import com.sirius.model.bo.TradeRefundResultBO;
import com.sirius.model.enums.NotifyType;
import com.sirius.model.enums.RefundType;
import com.sirius.model.enums.TaskNotifyCategory;
import com.sirius.model.enums.TradeOrderStatus;
import com.sirius.model.po.GroupBuyOrder;
import com.sirius.model.po.GroupBuyOrderList;
import com.sirius.model.po.NotifyTask;
import com.sirius.mq.listener.RefundSuccessMessageListener;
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
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.stream.Collectors;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 41 / 2-27 已支付未成团退单流程纯内存回归单元测试（零外部依赖，随 CI 自动执行）。
 */
public class PaidUnformedRefundUnitTest {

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

        // 同步执行提交到线程池的 Runnable，使纯内存测试确定性验证异步通知行为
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

        Paid2RefundStrategy paidStrategy = new Paid2RefundStrategy();
        ReflectionTestUtils.setField(paidStrategy, "tradeRepository", realTradeRepository);
        ReflectionTestUtils.setField(paidStrategy, "tradeTaskService", tradeTaskService);
        ReflectionTestUtils.setField(paidStrategy, "threadPoolExecutor", threadPoolExecutor);

        Map<String, IRefundOrderStrategy> strategyMap = new HashMap<>();
        strategyMap.put("unpaid2RefundStrategy", unpaidStrategy);
        strategyMap.put("paid2RefundStrategy", paidStrategy);
        strategyMap.put("paidTeam2RefundStrategy", new PaidTeam2RefundStrategy());

        tradeRefundService = new TradeRefundServiceImpl(realTradeRepository, strategyMap);
    }

    @Test
    public void test_paidUnformedRefundEndToEndWithAsyncNotifyDispatch() throws Exception {
        GroupBuyOrderList paidRecord = GroupBuyOrderList.builder()
                .userId("xfg02")
                .teamId("15721600")
                .orderId("630306594433")
                .outTradeNo("061974054911")
                .status(TradeOrderStatus.COMPLETE.getCode())
                .build();
        GroupBuyOrder progressTeam = GroupBuyOrder.builder()
                .teamId("15721600")
                .activityId(100123L)
                .targetCount(3)
                .completeCount(1)
                .lockCount(2)
                .status(GroupBuyOrderStatus.progress.getCode())
                .notifyType("MQ")
                .build();

        when(groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(any(GroupBuyOrderList.class)))
                .thenReturn(paidRecord);
        when(groupBuyOrderDao.queryGroupBuyTeamByTeamId("15721600")).thenReturn(progressTeam);
        when(groupBuyOrderListDao.paid2Refund(any(GroupBuyOrderList.class))).thenReturn(1);
        when(groupBuyOrderDao.paid2Refund(any(GroupBuyOrder.class))).thenReturn(1);
        when(tradeTaskService.execNotifyJob(any(NotifyTaskBO.class)))
                .thenReturn(Collections.singletonMap("successCount", 1));

        TradeRefundResultBO result = tradeRefundService.refundOrder(TradeRefundBO.builder()
                .userId("xfg02")
                .outTradeNo("061974054911")
                .source("s01")
                .channel("c01")
                .build());

        Assertions.assertEquals("xfg02", result.getUserId());
        Assertions.assertEquals("630306594433", result.getOrderId());
        Assertions.assertEquals("15721600", result.getTeamId());
        Assertions.assertEquals(TradeRefundResultBO.Behavior.SUCCESS, result.getBehavior());

        ArgumentCaptor<GroupBuyOrderList> listCaptor = ArgumentCaptor.forClass(GroupBuyOrderList.class);
        ArgumentCaptor<GroupBuyOrder> teamCaptor = ArgumentCaptor.forClass(GroupBuyOrder.class);
        ArgumentCaptor<NotifyTask> taskPoCaptor = ArgumentCaptor.forClass(NotifyTask.class);
        ArgumentCaptor<NotifyTaskBO> taskBoCaptor = ArgumentCaptor.forClass(NotifyTaskBO.class);

        InOrder order = inOrder(groupBuyOrderListDao, groupBuyOrderDao, notifyTaskDao, threadPoolExecutor, tradeTaskService);
        order.verify(groupBuyOrderListDao).paid2Refund(listCaptor.capture());
        order.verify(groupBuyOrderDao).paid2Refund(teamCaptor.capture());
        order.verify(notifyTaskDao).insert(taskPoCaptor.capture());
        order.verify(threadPoolExecutor).execute(any(Runnable.class));
        order.verify(tradeTaskService).execNotifyJob(taskBoCaptor.capture());

        Assertions.assertEquals("xfg02", listCaptor.getValue().getUserId());
        Assertions.assertEquals("630306594433", listCaptor.getValue().getOrderId());
        Assertions.assertEquals("15721600", teamCaptor.getValue().getTeamId());
        Assertions.assertEquals(Integer.valueOf(-1), teamCaptor.getValue().getLockCount());
        Assertions.assertEquals(Integer.valueOf(-1), teamCaptor.getValue().getCompleteCount());

        NotifyTask savedTask = taskPoCaptor.getValue();
        Assertions.assertEquals(Long.valueOf(100123L), savedTask.getActivityId());
        Assertions.assertEquals("15721600", savedTask.getTeamId());
        Assertions.assertEquals(TaskNotifyCategory.TRADE_PAID2REFUND.getCode(), savedTask.getNotifyCategory());
        Assertions.assertEquals(NotifyType.MQ.getCode(), savedTask.getNotifyType());
        Assertions.assertEquals("topic.team_refund", savedTask.getNotifyMQ());
        Assertions.assertEquals(Integer.valueOf(0), savedTask.getNotifyCount());
        Assertions.assertEquals(Integer.valueOf(0), savedTask.getNotifyStatus());
        Assertions.assertEquals("15721600_trade_paid2refund_630306594433", savedTask.getUuid());

        JSONObject payload = JSON.parseObject(savedTask.getParameterJson());
        Assertions.assertEquals(RefundType.PAID_UNFORMED.getCode(), payload.getString("type"));
        Assertions.assertEquals("xfg02", payload.getString("userId"));
        Assertions.assertEquals("15721600", payload.getString("teamId"));
        Assertions.assertEquals("630306594433", payload.getString("orderId"));
        Assertions.assertEquals(Long.valueOf(100123L), payload.getLong("activityId"));

        NotifyTaskBO dispatched = taskBoCaptor.getValue();
        Assertions.assertEquals("15721600", dispatched.getTeamId());
        Assertions.assertEquals("topic.team_refund", dispatched.getNotifyMQ());
        Assertions.assertEquals(savedTask.getUuid(), dispatched.getUuid());
        Assertions.assertEquals(savedTask.getParameterJson(), dispatched.getParameterJson());
    }

    @Test
    public void test_paid2RefundThrowsUpdateZeroWhenOrderListCasFails() {
        TradeRefundOrderBO refundOrder = TradeRefundOrderBO.builder()
                .userId("xfg02").teamId("15721600").activityId(100123L).orderId("630306594433").build();

        when(groupBuyOrderListDao.paid2Refund(any())).thenReturn(0);
        try {
            realTradeRepository.paid2Refund(refundOrder, -1, -1);
            Assertions.fail("明细 CAS 更新 0 行必须抛 UPDATE_ZERO");
        } catch (AppException e) {
            Assertions.assertEquals(ResponseCode.UPDATE_ZERO.getCode(), e.getCode());
        }

        verify(groupBuyOrderDao, never()).paid2Refund(any());
        verify(notifyTaskDao, never()).insert(any());
    }

    @Test
    public void test_paid2RefundThrowsUpdateZeroWhenTeamUpdateFails() {
        TradeRefundOrderBO refundOrder = TradeRefundOrderBO.builder()
                .userId("xfg02").teamId("15721600").activityId(100123L).orderId("630306594433").build();

        when(groupBuyOrderListDao.paid2Refund(any())).thenReturn(1);
        when(groupBuyOrderDao.paid2Refund(any())).thenReturn(0);
        try {
            realTradeRepository.paid2Refund(refundOrder, -1, -1);
            Assertions.fail("团表更新 0 行（如并发刚成团或计数不足）必须抛 UPDATE_ZERO 并阻断任务插入");
        } catch (AppException e) {
            Assertions.assertEquals(ResponseCode.UPDATE_ZERO.getCode(), e.getCode());
        }

        verify(notifyTaskDao, never()).insert(any());
    }

    @Test
    public void test_asyncNotifyFailureDoesNotFailCommittedRefund() throws Exception {
        GroupBuyOrderList paidRecord = GroupBuyOrderList.builder()
                .userId("xfg02").teamId("15721600").orderId("630306594433")
                .status(TradeOrderStatus.COMPLETE.getCode()).build();
        GroupBuyOrder progressTeam = GroupBuyOrder.builder()
                .teamId("15721600").activityId(100123L).targetCount(3).completeCount(1).lockCount(2)
                .status(GroupBuyOrderStatus.progress.getCode()).notifyType("MQ").build();

        when(groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(any())).thenReturn(paidRecord);
        when(groupBuyOrderDao.queryGroupBuyTeamByTeamId("15721600")).thenReturn(progressTeam);
        when(groupBuyOrderListDao.paid2Refund(any())).thenReturn(1);
        when(groupBuyOrderDao.paid2Refund(any())).thenReturn(1);
        when(tradeTaskService.execNotifyJob(any(NotifyTaskBO.class)))
                .thenThrow(new RuntimeException("RabbitMQ temporarily unavailable"));

        TradeRefundResultBO result = tradeRefundService.refundOrder(TradeRefundBO.builder()
                .userId("xfg02").outTradeNo("061974054911").build());

        Assertions.assertEquals(TradeRefundResultBO.Behavior.SUCCESS, result.getBehavior());
        verify(notifyTaskDao, times(1)).insert(any(NotifyTask.class));
        verify(tradeTaskService, times(1)).execNotifyJob(any(NotifyTaskBO.class));
    }

    @Test
    public void test_transactionalAndMqListenerAndYamlConfigContracts() throws Exception {
        Method paid2RefundMethod = TradeRepository.class.getMethod(
                "paid2Refund", TradeRefundOrderBO.class, int.class, int.class);
        Assertions.assertNotNull(paid2RefundMethod.getAnnotation(Transactional.class),
                "TradeRepository.paid2Refund 必须标记 @Transactional");

        Method listenerMethod = RefundSuccessMessageListener.class.getMethod("listener", String.class);
        RabbitListener rabbitListener = listenerMethod.getAnnotation(RabbitListener.class);
        Assertions.assertNotNull(rabbitListener, "RefundSuccessMessageListener.listener 必须标记 @RabbitListener");
        Assertions.assertEquals("AUTO", rabbitListener.ackMode());
        QueueBinding binding = rabbitListener.bindings()[0];
        Assertions.assertEquals("${spring.rabbitmq.config.producer.topic_team_refund.queue}",
                binding.value().value());
        Assertions.assertEquals("${spring.rabbitmq.config.producer.exchange}",
                binding.exchange().value());
        Assertions.assertEquals("${spring.rabbitmq.config.producer.topic_team_refund.routing_key}",
                binding.key()[0]);

        try (InputStream is = getClass().getClassLoader().getResourceAsStream("application.yml")) {
            Assertions.assertNotNull(is, "找不到 application.yml");
            String yaml = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))
                    .lines().collect(Collectors.joining("\n"));
            Assertions.assertTrue(yaml.contains("topic_team_refund:"), "application.yml 缺少 topic_team_refund 配置");
            Assertions.assertTrue(yaml.contains("routing_key: topic.team_refund"));
            Assertions.assertTrue(yaml.contains("queue: group_buy_market_queue_2_topic_team_refund"));
        }
    }

    @Test
    public void test_paid2RefundMapperXmlSqlGuardsContract() throws Exception {
        Map<String, String> orderListSqls = parseMapperSqls("mybatis/mapper/group_buy_order_list_mapper.xml");
        Map<String, String> orderSqls = parseMapperSqls("mybatis/mapper/group_buy_order_mapper.xml");

        String listPaidRefundSql = normalizeSql(orderListSqls.get("paid2Refund"));
        Assertions.assertNotNull(listPaidRefundSql);
        Assertions.assertTrue(listPaidRefundSql.toLowerCase().contains("set status = 2"));
        Assertions.assertTrue(listPaidRefundSql.contains("user_id = #{userId}"));
        Assertions.assertTrue(listPaidRefundSql.contains("order_id = #{orderId}"));
        Assertions.assertTrue(listPaidRefundSql.toLowerCase().contains("status = 1"),
                "明细 paid2Refund 必须带 status = 1 旧状态 CAS 守卫");

        String teamPaidRefundSql = normalizeSql(orderSqls.get("paid2Refund"));
        Assertions.assertNotNull(teamPaidRefundSql);
        Assertions.assertTrue(teamPaidRefundSql.contains("lock_count = lock_count + #{lockCount}"));
        Assertions.assertTrue(teamPaidRefundSql.contains("complete_count = complete_count + #{completeCount}"));
        Assertions.assertTrue(teamPaidRefundSql.contains("team_id = #{teamId}"));
        Assertions.assertTrue(teamPaidRefundSql.toLowerCase().contains("status = 0"));
        Assertions.assertTrue(teamPaidRefundSql.contains("lock_count + #{lockCount} >= 0"),
                "团表 paid2Refund 必须包含 lock_count 防负守卫");
        Assertions.assertTrue(teamPaidRefundSql.contains("complete_count + #{completeCount} >= 0"),
                "团表 paid2Refund 必须包含 complete_count 防负守卫");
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
