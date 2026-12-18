package com.sirius.test.service.trade;

import com.sirius.client.IGroupBuyNotificationClient;
import com.sirius.common.enums.GroupBuyOrderStatus;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import com.sirius.mapper.IGroupBuyOrderDao;
import com.sirius.mapper.IGroupBuyOrderListDao;
import com.sirius.model.bo.GroupBuyTeamBO;
import com.sirius.model.bo.MarketPayOrderBO;
import com.sirius.model.bo.TradeRefundBO;
import com.sirius.model.bo.TradeRefundOrderBO;
import com.sirius.model.bo.TradeRefundResultBO;
import com.sirius.model.dto.request.LockMarketPayOrderRequestDTO;
import com.sirius.model.dto.request.SettlementMarketPayOrderRequestDTO;
import com.sirius.model.dto.response.LockMarketPayOrderResponseDTO;
import com.sirius.model.dto.response.SettlementMarketPayOrderResponseDTO;
import com.sirius.model.enums.RefundType;
import com.sirius.model.enums.TradeOrderStatus;
import com.sirius.model.po.GroupBuyOrder;
import com.sirius.model.po.GroupBuyOrderList;
import com.sirius.repository.TradeRepository;
import com.sirius.service.market.IMarketService;
import com.sirius.service.trade.impl.TradeRefundServiceImpl;
import com.sirius.service.trade.impl.TradeServiceImpl;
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
import org.springframework.stereotype.Service;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 40 / 2-26 未支付退单流程纯内存回归单元测试（零外部依赖，供本地与 GitHub Actions CI 自动执行）。
 */
public class TradeRefundFlowUnitTest {

    private IGroupBuyOrderDao groupBuyOrderDao;
    private IGroupBuyOrderListDao groupBuyOrderListDao;
    private TradeRepository realTradeRepository;
    private TradeRefundServiceImpl tradeRefundService;

    @BeforeEach
    public void setUp() {
        groupBuyOrderDao = Mockito.mock(IGroupBuyOrderDao.class);
        groupBuyOrderListDao = Mockito.mock(IGroupBuyOrderListDao.class);

        realTradeRepository = new TradeRepository();
        ReflectionTestUtils.setField(realTradeRepository, "groupBuyOrderDao", groupBuyOrderDao);
        ReflectionTestUtils.setField(realTradeRepository, "groupBuyOrderListDao", groupBuyOrderListDao);
        ReflectionTestUtils.setField(realTradeRepository, "topicTeamSuccess", "topic.team_success");

        Unpaid2RefundStrategy unpaidStrategy = new Unpaid2RefundStrategy();
        ReflectionTestUtils.setField(unpaidStrategy, "tradeRepository", realTradeRepository);

        Map<String, IRefundOrderStrategy> strategyMap = new HashMap<>();
        strategyMap.put("unpaid2RefundStrategy", unpaidStrategy);
        strategyMap.put("paid2RefundStrategy", new Paid2RefundStrategy());
        strategyMap.put("paidTeam2RefundStrategy", new PaidTeam2RefundStrategy());

        tradeRefundService = new TradeRefundServiceImpl(realTradeRepository, strategyMap);
    }

    @Test
    public void test_refundTypeRoutingMatrixAndOrderStatusLabel() {
        Assertions.assertEquals("用户退单", TradeOrderStatus.CLOSE.getInfo());

        Assertions.assertEquals(RefundType.UNPAID_UNLOCK,
                RefundType.getRefundType(GroupBuyOrderStatus.progress, TradeOrderStatus.CREATE));
        Assertions.assertEquals(RefundType.PAID_UNFORMED,
                RefundType.getRefundType(GroupBuyOrderStatus.progress, TradeOrderStatus.COMPLETE));
        Assertions.assertEquals(RefundType.PAID_FORMED,
                RefundType.getRefundType(GroupBuyOrderStatus.complete, TradeOrderStatus.COMPLETE));

        GroupBuyOrderStatus[] invalidTeams = {
                GroupBuyOrderStatus.complete, GroupBuyOrderStatus.fail, GroupBuyOrderStatus.fail, null
        };
        TradeOrderStatus[] invalidOrders = {
                TradeOrderStatus.CREATE, TradeOrderStatus.CREATE, TradeOrderStatus.COMPLETE, TradeOrderStatus.CREATE
        };
        for (int i = 0; i < invalidTeams.length; i++) {
            try {
                RefundType.getRefundType(invalidTeams[i], invalidOrders[i]);
                Assertions.fail("应拦截不支持的状态组合: " + invalidTeams[i] + " / " + invalidOrders[i]);
            } catch (AppException e) {
                Assertions.assertEquals(ResponseCode.E0107.getCode(), e.getCode());
            }
        }
    }

    @Test
    public void test_unpaidRefundSuccess_endToEndWithRealRepositoryAndStrategy() throws Exception {
        GroupBuyOrderList orderRecord = GroupBuyOrderList.builder()
                .userId("xfg02")
                .teamId("15721600")
                .orderId("630306594433")
                .outTradeNo("061974054911")
                .status(TradeOrderStatus.CREATE.getCode())
                .build();
        GroupBuyOrder teamRecord = GroupBuyOrder.builder()
                .teamId("15721600")
                .activityId(100123L)
                .targetCount(3)
                .completeCount(0)
                .lockCount(2)
                .status(GroupBuyOrderStatus.progress.getCode())
                .notifyType("MQ")
                .build();

        when(groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(any(GroupBuyOrderList.class)))
                .thenReturn(orderRecord);
        when(groupBuyOrderDao.queryGroupBuyTeamByTeamId("15721600")).thenReturn(teamRecord);
        when(groupBuyOrderListDao.unpaid2Refund(any(GroupBuyOrderList.class))).thenReturn(1);
        when(groupBuyOrderDao.unpaid2Refund(any(GroupBuyOrder.class))).thenReturn(1);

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
        InOrder inOrder = inOrder(groupBuyOrderListDao, groupBuyOrderDao);
        inOrder.verify(groupBuyOrderListDao).unpaid2Refund(listCaptor.capture());
        inOrder.verify(groupBuyOrderDao).unpaid2Refund(teamCaptor.capture());

        Assertions.assertEquals("xfg02", listCaptor.getValue().getUserId());
        Assertions.assertEquals("630306594433", listCaptor.getValue().getOrderId());
        Assertions.assertEquals("15721600", teamCaptor.getValue().getTeamId());
        Assertions.assertEquals(Integer.valueOf(-1), teamCaptor.getValue().getLockCount());
    }

    @Test
    public void test_refundIdempotentRepeatWhenAlreadyClosed() throws Exception {
        GroupBuyOrderList closedRecord = GroupBuyOrderList.builder()
                .userId("xfg02")
                .teamId("15721600")
                .orderId("630306594433")
                .outTradeNo("061974054911")
                .status(TradeOrderStatus.CLOSE.getCode())
                .build();
        when(groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(any(GroupBuyOrderList.class)))
                .thenReturn(closedRecord);

        TradeRefundResultBO result = tradeRefundService.refundOrder(TradeRefundBO.builder()
                .userId("xfg02")
                .outTradeNo("061974054911")
                .build());

        Assertions.assertEquals(TradeRefundResultBO.Behavior.REPEAT, result.getBehavior());
        Assertions.assertEquals("630306594433", result.getOrderId());
        Assertions.assertEquals("15721600", result.getTeamId());
        verify(groupBuyOrderDao, never()).queryGroupBuyTeamByTeamId(any());
        verify(groupBuyOrderListDao, never()).unpaid2Refund(any());
        verify(groupBuyOrderDao, never()).unpaid2Refund(any());
    }

    @Test
    public void test_refundValidationAndNotFoundProtection() throws Exception {
        try {
            tradeRefundService.refundOrder(TradeRefundBO.builder().userId(" ").outTradeNo("123").build());
            Assertions.fail("空 userId 应抛 ILLEGAL_PARAMETER");
        } catch (AppException e) {
            Assertions.assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), e.getCode());
        }

        when(groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(any())).thenReturn(null);
        try {
            tradeRefundService.refundOrder(TradeRefundBO.builder().userId("xfg02").outTradeNo("not_found").build());
            Assertions.fail("查无此单应抛 E0104");
        } catch (AppException e) {
            Assertions.assertEquals(ResponseCode.E0104.getCode(), e.getCode());
        }

        when(groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(any())).thenReturn(
                GroupBuyOrderList.builder()
                        .userId("xfg02").teamId("99999999").orderId("111").status(0).build());
        when(groupBuyOrderDao.queryGroupBuyTeamByTeamId("99999999")).thenReturn(null);
        try {
            tradeRefundService.refundOrder(TradeRefundBO.builder().userId("xfg02").outTradeNo("061974054911").build());
            Assertions.fail("查无团记录应抛 E0104");
        } catch (AppException e) {
            Assertions.assertEquals(ResponseCode.E0104.getCode(), e.getCode());
        }
    }

    @Test
    public void test_placeholderStrategiesFailFastInsteadOfFakeSuccess() throws Exception {
        GroupBuyOrderList paidOrder = GroupBuyOrderList.builder()
                .userId("xfg02").teamId("15721600").orderId("630306594433")
                .status(TradeOrderStatus.COMPLETE.getCode()).build();
        when(groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(any())).thenReturn(paidOrder);

        when(groupBuyOrderDao.queryGroupBuyTeamByTeamId("15721600")).thenReturn(
                GroupBuyOrder.builder().teamId("15721600").status(GroupBuyOrderStatus.progress.getCode()).notifyType("MQ").build());
        try {
            tradeRefundService.refundOrder(TradeRefundBO.builder().userId("xfg02").outTradeNo("o1").build());
            Assertions.fail("Paid2RefundStrategy 必须快速失败，不能返回假 SUCCESS");
        } catch (UnsupportedOperationException expected) {
            Assertions.assertTrue(expected.getMessage().contains("已支付未成团"));
        }

        when(groupBuyOrderDao.queryGroupBuyTeamByTeamId("15721600")).thenReturn(
                GroupBuyOrder.builder().teamId("15721600").status(GroupBuyOrderStatus.complete.getCode()).notifyType("MQ").build());
        try {
            tradeRefundService.refundOrder(TradeRefundBO.builder().userId("xfg02").outTradeNo("o1").build());
            Assertions.fail("PaidTeam2RefundStrategy 必须快速失败，不能返回假 SUCCESS");
        } catch (UnsupportedOperationException expected) {
            Assertions.assertTrue(expected.getMessage().contains("已支付已成团"));
        }
    }

    @Test
    public void test_unpaidRefundThrowsUpdateZeroOnCasConflict() {
        TradeRefundOrderBO refundOrder = TradeRefundOrderBO.builder()
                .userId("xfg02").teamId("15721600").orderId("630306594433").build();

        when(groupBuyOrderListDao.unpaid2Refund(any())).thenReturn(0);
        try {
            realTradeRepository.unpaid2Refund(refundOrder, -1);
            Assertions.fail("明细更新 0 行必须抛 UPDATE_ZERO");
        } catch (AppException e) {
            Assertions.assertEquals(ResponseCode.UPDATE_ZERO.getCode(), e.getCode());
        }
        verify(groupBuyOrderDao, never()).unpaid2Refund(any());

        when(groupBuyOrderListDao.unpaid2Refund(any())).thenReturn(1);
        when(groupBuyOrderDao.unpaid2Refund(any())).thenReturn(0);
        try {
            realTradeRepository.unpaid2Refund(refundOrder, -1);
            Assertions.fail("团表更新 0 行必须抛 UPDATE_ZERO");
        } catch (AppException e) {
            Assertions.assertEquals(ResponseCode.UPDATE_ZERO.getCode(), e.getCode());
        }
    }

    @Test
    public void test_springBeanNamesAndTransactionalAnnotationContract() throws Exception {
        Assertions.assertEquals(RefundType.UNPAID_UNLOCK.getStrategy(),
                Unpaid2RefundStrategy.class.getAnnotation(Service.class).value());
        Assertions.assertEquals(RefundType.PAID_UNFORMED.getStrategy(),
                Paid2RefundStrategy.class.getAnnotation(Service.class).value());
        Assertions.assertEquals(RefundType.PAID_FORMED.getStrategy(),
                PaidTeam2RefundStrategy.class.getAnnotation(Service.class).value());

        Method unpaid2RefundMethod = TradeRepository.class.getMethod("unpaid2Refund", TradeRefundOrderBO.class, int.class);
        Transactional tx = unpaid2RefundMethod.getAnnotation(Transactional.class);
        Assertions.assertNotNull(tx, "TradeRepository.unpaid2Refund 必须标记 @Transactional");
    }

    @Test
    public void test_lockMarketPayOrderStateGuardsAfterRemovingStatusZero() throws Exception {
        TradeRepository mockRepo = Mockito.mock(TradeRepository.class);
        IMarketService mockMarketService = Mockito.mock(IMarketService.class);
        IGroupBuyNotificationClient mockNotifyClient = Mockito.mock(IGroupBuyNotificationClient.class);

        TradeServiceImpl tradeService = new TradeServiceImpl();
        ReflectionTestUtils.setField(tradeService, "repository", mockRepo);
        ReflectionTestUtils.setField(tradeService, "marketService", mockMarketService);
        ReflectionTestUtils.setField(tradeService, "notificationClient", mockNotifyClient);

        LockMarketPayOrderRequestDTO req = new LockMarketPayOrderRequestDTO();
        req.setUserId("xfg02");
        req.setActivityId(100123L);
        req.setGoodsId("9890001");
        req.setSource("s01");
        req.setChannel("c01");
        req.setOutTradeNo("061974054911");

        when(mockRepo.queryMarketPayOrderByOutTradeNo("xfg02", "061974054911")).thenReturn(
                MarketPayOrderBO.builder()
                        .orderId("630306594433")
                        .originalPrice(new BigDecimal("100"))
                        .deductionPrice(new BigDecimal("10"))
                        .payPrice(new BigDecimal("90"))
                        .tradeOrderStatus(TradeOrderStatus.CREATE)
                        .build());
        LockMarketPayOrderResponseDTO reused = tradeService.lockMarketPayOrder(req);
        Assertions.assertEquals("630306594433", reused.getOrderId());
        Assertions.assertEquals(TradeOrderStatus.CREATE.getCode(), reused.getTradeOrderStatus());
        verify(mockMarketService, never()).indexMarketTrial(any());

        for (TradeOrderStatus terminal : new TradeOrderStatus[]{TradeOrderStatus.CLOSE, TradeOrderStatus.COMPLETE}) {
            when(mockRepo.queryMarketPayOrderByOutTradeNo("xfg02", "061974054911")).thenReturn(
                    MarketPayOrderBO.builder()
                            .orderId("630306594433")
                            .tradeOrderStatus(terminal)
                            .build());
            try {
                tradeService.lockMarketPayOrder(req);
                Assertions.fail("终态订单 " + terminal + " 不允许使用同一 outTradeNo 复用或穿透重锁");
            } catch (AppException e) {
                Assertions.assertEquals(ResponseCode.E0104.getCode(), e.getCode());
            }
        }
        verify(mockMarketService, never()).indexMarketTrial(any());
        verify(mockRepo, never()).lockMarketPayOrder(any(), any(), any(), any());
    }

    @Test
    public void test_settlementMarketPayOrderWhitelistGuard() throws Exception {
        TradeRepository mockRepo = Mockito.mock(TradeRepository.class);
        TradeServiceImpl tradeService = new TradeServiceImpl();
        ReflectionTestUtils.setField(tradeService, "repository", mockRepo);
        ReflectionTestUtils.setField(tradeService, "marketService", Mockito.mock(IMarketService.class));
        ReflectionTestUtils.setField(tradeService, "notificationClient", Mockito.mock(IGroupBuyNotificationClient.class));

        when(mockRepo.isSCBlackIntercept("s01", "c01")).thenReturn(false);
        // 预先 stub 合法未过期拼团，确保对 CLOSE/COMPLETE 的拦截真正来自白名单守卫而非后续 team==null
        when(mockRepo.queryGroupBuyTeamByTeamId("t1")).thenReturn(
                GroupBuyTeamBO.builder()
                        .teamId("t1")
                        .activityId(100123L)
                        .validEndTime(new Date(System.currentTimeMillis() + 60_000L))
                        .build());

        SettlementMarketPayOrderRequestDTO req = new SettlementMarketPayOrderRequestDTO();
        req.setUserId("xfg02");
        req.setSource("s01");
        req.setChannel("c01");
        req.setOutTradeNo("061974054911");
        req.setOutTradeTime(new Date());

        MarketPayOrderBO[] rejectedOrders = {
                null,
                MarketPayOrderBO.builder().teamId("t1").orderId("o1").tradeOrderStatus(TradeOrderStatus.CLOSE).build(),
                MarketPayOrderBO.builder().teamId("t1").orderId("o1").tradeOrderStatus(TradeOrderStatus.COMPLETE).build()
        };
        for (MarketPayOrderBO order : rejectedOrders) {
            when(mockRepo.queryMarketPayOrderByOutTradeNo("xfg02", "061974054911")).thenReturn(order);
            try {
                tradeService.settlementMarketPayOrder(req);
                Assertions.fail("非 CREATE 订单不应进入结算: " + order);
            } catch (AppException e) {
                Assertions.assertEquals(ResponseCode.E0104.getCode(), e.getCode());
            }
        }
        verify(mockRepo, never()).settlementMarketPayOrder(any(), any(), any());

        when(mockRepo.queryMarketPayOrderByOutTradeNo("xfg02", "061974054911")).thenReturn(
                MarketPayOrderBO.builder().teamId("t1").orderId("o1").tradeOrderStatus(TradeOrderStatus.CREATE).build());
        when(mockRepo.settlementMarketPayOrder(eq("xfg02"), any(GroupBuyTeamBO.class), eq(req))).thenReturn(false);

        SettlementMarketPayOrderResponseDTO resp = tradeService.settlementMarketPayOrder(req);
        Assertions.assertEquals("t1", resp.getTeamId());
        verify(mockRepo, times(1)).settlementMarketPayOrder(eq("xfg02"), any(GroupBuyTeamBO.class), eq(req));
    }

    @Test
    public void test_mapperXmlSqlGuardsContract() throws Exception {
        Map<String, String> orderListSqls = parseMapperSqls("mybatis/mapper/group_buy_order_list_mapper.xml");
        Map<String, String> orderSqls = parseMapperSqls("mybatis/mapper/group_buy_order_mapper.xml");

        String queryByOutTradeNo = normalizeSql(orderListSqls.get("queryGroupBuyOrderRecordByOutTradeNo"));
        Assertions.assertNotNull(queryByOutTradeNo);
        Assertions.assertFalse(queryByOutTradeNo.toLowerCase().contains("status = 0"),
                "queryGroupBuyOrderRecordByOutTradeNo 不应写死 status = 0");

        String completeSql = normalizeSql(orderListSqls.get("updateOrderListStatus2COMPLETE"));
        Assertions.assertNotNull(completeSql);
        Assertions.assertTrue(completeSql.toLowerCase().contains("and status = 0"),
                "updateOrderListStatus2COMPLETE 必须包含 and status = 0 CAS 守卫");

        String listRefundSql = normalizeSql(orderListSqls.get("unpaid2Refund"));
        Assertions.assertNotNull(listRefundSql);
        Assertions.assertTrue(listRefundSql.toLowerCase().contains("set status = 2"));
        Assertions.assertTrue(listRefundSql.contains("user_id = #{userId}"));
        Assertions.assertTrue(listRefundSql.contains("order_id = #{orderId}"));
        Assertions.assertTrue(listRefundSql.toLowerCase().contains("status = 0"));

        String teamRefundSql = normalizeSql(orderSqls.get("unpaid2Refund"));
        Assertions.assertNotNull(teamRefundSql);
        Assertions.assertTrue(teamRefundSql.contains("lock_count = lock_count + #{lockCount}"));
        Assertions.assertTrue(teamRefundSql.contains("team_id = #{teamId}"));
        Assertions.assertTrue(teamRefundSql.toLowerCase().contains("status = 0"));
        Assertions.assertTrue(teamRefundSql.contains("lock_count + #{lockCount} >= 0"),
                "团表 unpaid2Refund 必须包含防负值守卫");

        String countSql = normalizeSql(orderListSqls.get("queryOrderCountByActivityId"));
        Assertions.assertNotNull(countSql);
        Assertions.assertFalse(countSql.toLowerCase().contains("status"));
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
