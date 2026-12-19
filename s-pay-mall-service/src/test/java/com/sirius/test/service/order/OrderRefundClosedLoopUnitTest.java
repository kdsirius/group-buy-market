package com.sirius.test.service.order;

import com.alibaba.fastjson2.JSON;
import com.alipay.api.AlipayApiException;
import com.alipay.api.domain.AlipayTradeRefundModel;
import com.alipay.api.request.AlipayTradeRefundRequest;
import com.alipay.api.response.AlipayTradeRefundResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sirius.client.AlipayClient;
import com.sirius.client.GroupBuyMarketClient;
import com.sirius.client.IGroupBuyMarketClient;
import com.sirius.client.IGroupBuyMarketService;
import com.sirius.client.IPaymentClient;
import com.sirius.client.IProductClient;
import com.sirius.client.MockPaymentClient;
import com.sirius.common.exception.AppException;
import com.sirius.config.Retrofit2Config;
import com.sirius.mapper.IOrderDao;
import com.sirius.model.Order;
import com.sirius.model.TeamRefundNotifyBO;
import com.sirius.model.dto.request.RefundMarketPayOrderRequestDTO;
import com.sirius.model.dto.response.LockMarketPayOrderResponseDTO;
import com.sirius.model.dto.response.RefundMarketPayOrderResponseDTO;
import com.sirius.model.dto.response.Response;
import com.sirius.model.enums.MarketType;
import com.sirius.model.enums.OrderStatus;
import com.sirius.mq.listener.RefundSuccessMessageListener;
import com.sirius.mq.message.TeamRefundSuccessMessage;
import com.sirius.mq.publisher.RabbitMessagePublisher;
import com.sirius.repository.OrderRepository;
import com.sirius.service.order.IOrderService;
import com.sirius.service.order.impl.OrderServiceImpl;
import okhttp3.MediaType;
import okhttp3.ResponseBody;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import retrofit2.Call;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 47 / 3-8 双服务退单分流、WAIT_REFUND CAS 守卫、MQ 退款消费幂等与支付双模式纯内存单测（零外部依赖）。
 */
@ExtendWith(MockitoExtension.class)
public class OrderRefundClosedLoopUnitTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private IProductClient productClient;
    @Mock
    private IGroupBuyMarketClient groupBuyMarketClient;
    @Mock
    private IPaymentClient paymentClient;
    @Mock
    private RabbitMessagePublisher rabbitMessagePublisher;

    private OrderServiceImpl orderService;

    @BeforeEach
    public void setUp() {
        orderService = new OrderServiceImpl(
                orderRepository, productClient, groupBuyMarketClient, paymentClient, rabbitMessagePublisher);
    }

    @Test
    public void test_refundOrder_waitRefundAndClose_rejected() {
        Order waitRefund = buildOrder("xfg02", "200000000001", MarketType.GROUP_BUY_MARKET, OrderStatus.WAIT_REFUND);
        Order closed = buildOrder("xfg02", "200000000002", MarketType.NO_MARKET, OrderStatus.CLOSE);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000001")).thenReturn(waitRefund);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000002")).thenReturn(closed);

        assertFalse(orderService.refundOrder("xfg02", "200000000001"));
        assertFalse(orderService.refundOrder("xfg02", "200000000002"));

        verify(orderRepository, never()).refundOrder(anyString(), anyString());
        verify(orderRepository, never()).markOrderWaitRefund(anyString(), anyString());
        verifyNoInteractions(groupBuyMarketClient, paymentClient, rabbitMessagePublisher);
    }

    @Test
    public void test_refundOrder_normalUnpaid_closeLocallyNoRpcOrRefund() {
        Order createOrder = buildOrder("xfg02", "200000000003", MarketType.NO_MARKET, OrderStatus.CREATE);
        Order payWaitOrder = buildOrder("xfg02", "200000000004", MarketType.NO_MARKET, OrderStatus.PAY_WAIT);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000003")).thenReturn(createOrder);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000004")).thenReturn(payWaitOrder);
        when(orderRepository.refundOrder("xfg02", "200000000003")).thenReturn(true);
        when(orderRepository.refundOrder("xfg02", "200000000004")).thenReturn(true);

        assertTrue(orderService.refundOrder("xfg02", "200000000003"));
        assertTrue(orderService.refundOrder("xfg02", "200000000004"));

        verify(orderRepository).refundOrder("xfg02", "200000000003");
        verify(orderRepository).refundOrder("xfg02", "200000000004");
        verify(orderRepository, never()).markOrderWaitRefund(anyString(), anyString());
        verifyNoInteractions(groupBuyMarketClient, paymentClient);
    }

    @Test
    public void test_refundOrder_normalPaid_waitRefundThenRefundThenClose_andFailureKeepsWaitRefund() throws Exception {
        // 1. 正常路径：不调拼团，先 CAS WAIT_REFUND -> 调支付退款 -> 再置 CLOSE
        Order paidNormal = buildOrder("xfg02", "200000000005", MarketType.NO_MARKET, OrderStatus.DEAL_DONE);
        paidNormal.setPayAmount(new BigDecimal("100.00"));
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000005")).thenReturn(paidNormal);
        when(orderRepository.markOrderWaitRefund("xfg02", "200000000005")).thenReturn(true);
        when(paymentClient.doRefundOrder(eq("200000000005"), eq(new BigDecimal("100.00")), anyString())).thenReturn(true);
        when(orderRepository.refundOrder("xfg02", "200000000005")).thenReturn(true);

        assertTrue(orderService.refundOrder("xfg02", "200000000005"));

        InOrder inOrder = inOrder(orderRepository, paymentClient);
        inOrder.verify(orderRepository).markOrderWaitRefund("xfg02", "200000000005");
        inOrder.verify(paymentClient).doRefundOrder(eq("200000000005"), eq(new BigDecimal("100.00")), anyString());
        inOrder.verify(orderRepository).refundOrder("xfg02", "200000000005");
        verifyNoInteractions(groupBuyMarketClient);

        // 2. 退款失败路径：抛 AppException 且不置 CLOSE（留在 WAIT_REFUND 防吞钱与并发双退）
        Order paidNormalFail = buildOrder("xfg02", "200000000006", MarketType.NO_MARKET, OrderStatus.PAY_SUCCESS);
        paidNormalFail.setPayAmount(new BigDecimal("99.50"));
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000006")).thenReturn(paidNormalFail);
        when(orderRepository.markOrderWaitRefund("xfg02", "200000000006")).thenReturn(true);
        when(paymentClient.doRefundOrder(eq("200000000006"), eq(new BigDecimal("99.50")), anyString())).thenReturn(false);

        AppException ex = assertThrows(AppException.class,
                () -> orderService.refundOrder("xfg02", "200000000006"));
        assertEquals("REFUND_FAILED", ex.getCode());
        verify(orderRepository, never()).refundOrder("xfg02", "200000000006");
    }

    @Test
    public void test_refundOrder_groupBuyUnpaid_callMarketThenClose_andRpcErrorAborts() {
        // 1. 正常路径：先调拼团退单 -> 再本地置 CLOSE，不触发资金退款
        Order groupUnpaid = buildOrder("xfg02", "200000000007", MarketType.GROUP_BUY_MARKET, OrderStatus.PAY_WAIT);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000007")).thenReturn(groupUnpaid);
        when(orderRepository.refundOrder("xfg02", "200000000007")).thenReturn(true);

        assertTrue(orderService.refundOrder("xfg02", "200000000007"));

        InOrder inOrder = inOrder(groupBuyMarketClient, orderRepository);
        inOrder.verify(groupBuyMarketClient).refundMarketPayOrder("xfg02", "200000000007");
        inOrder.verify(orderRepository).refundOrder("xfg02", "200000000007");
        verify(orderRepository, never()).markOrderWaitRefund(anyString(), anyString());
        verifyNoInteractions(paymentClient);

        // 2. 拼团 RPC 失败时中断，严禁误关本地单
        Order groupUnpaidErr = buildOrder("xfg02", "200000000008", MarketType.GROUP_BUY_MARKET, OrderStatus.PAY_WAIT);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000008")).thenReturn(groupUnpaidErr);
        doThrow(new AppException("MKT_NETWORK", "连接超时"))
                .when(groupBuyMarketClient).refundMarketPayOrder("xfg02", "200000000008");

        assertThrows(AppException.class, () -> orderService.refundOrder("xfg02", "200000000008"));
        verify(orderRepository, never()).refundOrder("xfg02", "200000000008");
    }

    @Test
    public void test_refundOrder_groupBuyPaid_waitRefund_andFastMqCloseRace() {
        // 1. 正常路径：先调拼团退单 -> CAS 置 WAIT_REFUND，等待 MQ 异步退款（不在此处同步退款或置 CLOSE）
        Order groupPaid = buildOrder("xfg02", "200000000009", MarketType.GROUP_BUY_MARKET, OrderStatus.MARKET);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000009")).thenReturn(groupPaid);
        when(orderRepository.markOrderWaitRefund("xfg02", "200000000009")).thenReturn(true);

        assertTrue(orderService.refundOrder("xfg02", "200000000009"));

        InOrder inOrder = inOrder(groupBuyMarketClient, orderRepository);
        inOrder.verify(groupBuyMarketClient).refundMarketPayOrder("xfg02", "200000000009");
        inOrder.verify(orderRepository).markOrderWaitRefund("xfg02", "200000000009");
        verify(orderRepository, never()).refundOrder("xfg02", "200000000009");
        verifyNoInteractions(paymentClient);

        // 2. 极速 MQ 竞态：拼团发出的 MQ 先一步退款并置 CLOSE，markOrderWaitRefund CAS 返回 false，回查已是 CLOSE 仍返回 true
        Order groupPaidRace = buildOrder("xfg02", "200000000010", MarketType.GROUP_BUY_MARKET, OrderStatus.PAY_SUCCESS);
        Order closedAfterFastMq = buildOrder("xfg02", "200000000010", MarketType.GROUP_BUY_MARKET, OrderStatus.CLOSE);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000010"))
                .thenReturn(groupPaidRace)
                .thenReturn(closedAfterFastMq);
        when(orderRepository.markOrderWaitRefund("xfg02", "200000000010")).thenReturn(false);

        assertTrue(orderService.refundOrder("xfg02", "200000000010"));
        verify(groupBuyMarketClient).refundMarketPayOrder("xfg02", "200000000010");
        verify(orderRepository).markOrderWaitRefund("xfg02", "200000000010");
    }

    @Test
    @SuppressWarnings("unchecked")
    public void test_groupBuyMarketClient_refundMarketPayOrder_successRepeatAndErrors() throws Exception {
        IGroupBuyMarketService retrofitService = mock(IGroupBuyMarketService.class);
        GroupBuyMarketClient client = new GroupBuyMarketClient(retrofitService);
        ReflectionTestUtils.setField(client, "source", "s01");
        ReflectionTestUtils.setField(client, "channel", "c01");

        // 1. 首次 success 与幂等 repeat 均放行，且正确透传 source/channel/userId/outTradeNo
        Call<Response<RefundMarketPayOrderResponseDTO>> okCall = mock(Call.class);
        when(okCall.execute()).thenReturn(retrofit2.Response.success(Response.<RefundMarketPayOrderResponseDTO>builder()
                .code("0000").info("成功")
                .data(RefundMarketPayOrderResponseDTO.builder()
                        .userId("xfg02").orderId("gb01").teamId("t01").code("success").info("退单成功").build())
                .build()));

        Call<Response<RefundMarketPayOrderResponseDTO>> repeatCall = mock(Call.class);
        when(repeatCall.execute()).thenReturn(retrofit2.Response.success(Response.<RefundMarketPayOrderResponseDTO>builder()
                .code("0000").info("成功")
                .data(RefundMarketPayOrderResponseDTO.builder()
                        .userId("xfg02").orderId("gb01").teamId("t01").code("repeat").info("重复退单").build())
                .build()));

        when(retrofitService.refundMarketPayOrder(any(RefundMarketPayOrderRequestDTO.class)))
                .thenReturn(okCall)
                .thenReturn(repeatCall);

        assertDoesNotThrow(() -> client.refundMarketPayOrder("xfg02", "200000000011"));
        assertDoesNotThrow(() -> client.refundMarketPayOrder("xfg02", "200000000011"));

        ArgumentCaptor<RefundMarketPayOrderRequestDTO> reqCaptor =
                ArgumentCaptor.forClass(RefundMarketPayOrderRequestDTO.class);
        verify(retrofitService, times(2)).refundMarketPayOrder(reqCaptor.capture());
        assertEquals("s01", reqCaptor.getValue().getSource());
        assertEquals("c01", reqCaptor.getValue().getChannel());
        assertEquals("xfg02", reqCaptor.getValue().getUserId());
        assertEquals("200000000011", reqCaptor.getValue().getOutTradeNo());

        // 2. HTTP 500、业务拒绝、非法内层 behavior/userId 失配、IO 异常均抛 AppException（严禁吞异常）
        Call<Response<RefundMarketPayOrderResponseDTO>> httpErrCall = mock(Call.class);
        when(httpErrCall.execute()).thenReturn(retrofit2.Response.error(
                500, ResponseBody.create(MediaType.parse("application/json"), "error")));
        when(retrofitService.refundMarketPayOrder(any())).thenReturn(httpErrCall);
        assertEquals("MKT_HTTP", assertThrows(AppException.class,
                () -> client.refundMarketPayOrder("xfg02", "200000000012")).getCode());

        Call<Response<RefundMarketPayOrderResponseDTO>> rejectedCall = mock(Call.class);
        when(rejectedCall.execute()).thenReturn(retrofit2.Response.success(Response.<RefundMarketPayOrderResponseDTO>builder()
                .code("E0104").info("无此拼团订单").build()));
        when(retrofitService.refundMarketPayOrder(any())).thenReturn(rejectedCall);
        assertEquals("MKT_REJECTED", assertThrows(AppException.class,
                () -> client.refundMarketPayOrder("xfg02", "200000000013")).getCode());

        Call<Response<RefundMarketPayOrderResponseDTO>> badDataCall = mock(Call.class);
        when(badDataCall.execute()).thenReturn(retrofit2.Response.success(Response.<RefundMarketPayOrderResponseDTO>builder()
                .code("0000").info("成功")
                .data(RefundMarketPayOrderResponseDTO.builder()
                        .userId("other_user").code("fail").build())
                .build()));
        when(retrofitService.refundMarketPayOrder(any())).thenReturn(badDataCall);
        assertEquals("MKT_RESPONSE", assertThrows(AppException.class,
                () -> client.refundMarketPayOrder("xfg02", "200000000014")).getCode());

        Call<Response<RefundMarketPayOrderResponseDTO>> ioErrCall = mock(Call.class);
        when(ioErrCall.execute()).thenThrow(new IOException("connection refused"));
        when(retrofitService.refundMarketPayOrder(any())).thenReturn(ioErrCall);
        assertEquals("MKT_NETWORK", assertThrows(AppException.class,
                () -> client.refundMarketPayOrder("xfg02", "200000000015")).getCode());
    }

    @Test
    public void test_refundMqListener_poisonMessagesIgnored() {
        IOrderService mockService = mock(IOrderService.class);
        RefundSuccessMessageListener listener = new RefundSuccessMessageListener();
        ReflectionTestUtils.setField(listener, "orderService", mockService);

        assertDoesNotThrow(() -> listener.listener(null));
        assertDoesNotThrow(() -> listener.listener("   "));
        assertDoesNotThrow(() -> listener.listener("{malformed-json"));
        assertDoesNotThrow(() -> listener.listener("{\"type\":\"paid_unformed\",\"userId\":\"xfg02\"}"));
        assertDoesNotThrow(() -> listener.listener("{\"type\":\"unknown_type\",\"userId\":\"xfg02\",\"outTradeNo\":\"123\"}"));

        verifyNoInteractions(mockService);
    }

    @Test
    public void test_refundMqListener_unpaidUnlock_closeIdempotentlyNoMoneyRefund() {
        RefundSuccessMessageListener listener = new RefundSuccessMessageListener();
        ReflectionTestUtils.setField(listener, "orderService", orderService);

        // 1. 仍在 PAY_WAIT 的拼团单（如拼团侧 TimeoutRefundJob 自动超时退单）-> 幂等置 CLOSE，严禁资金退款
        Order payWaitOrder = buildOrder("xfg02", "200000000020", MarketType.GROUP_BUY_MARKET, OrderStatus.PAY_WAIT);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000020")).thenReturn(payWaitOrder);
        when(orderRepository.refundOrder("xfg02", "200000000020")).thenReturn(true);

        TeamRefundSuccessMessage msg1 = TeamRefundSuccessMessage.builder()
                .type("unpaid_unlock").userId("xfg02").teamId("t01").activityId(100123L)
                .orderId("gb20").outTradeNo("200000000020").build();
        assertDoesNotThrow(() -> listener.listener(JSON.toJSONString(msg1)));
        verify(orderRepository).refundOrder("xfg02", "200000000020");

        // 2. 已 CLOSE 订单收到重复未支付退单 MQ -> 幂等跳过
        Order closedOrder = buildOrder("xfg02", "200000000021", MarketType.GROUP_BUY_MARKET, OrderStatus.CLOSE);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000021")).thenReturn(closedOrder);

        TeamRefundSuccessMessage msg2 = TeamRefundSuccessMessage.builder()
                .type("unpaid_unlock").userId("xfg02").outTradeNo("200000000021").build();
        assertDoesNotThrow(() -> listener.listener(JSON.toJSONString(msg2)));
        verify(orderRepository, never()).refundOrder("xfg02", "200000000021");

        verifyNoInteractions(paymentClient);
    }

    @Test
    public void test_refundMqListener_paidRefund_successIdempotentAndRetryOnError() throws Exception {
        RefundSuccessMessageListener listener = new RefundSuccessMessageListener();
        ReflectionTestUtils.setField(listener, "orderService", orderService);

        // 1. 已支付退单（paid_unformed）：按实付 payAmount 退款后再置 CLOSE
        Order waitRefundOrder = buildOrder("xfg02", "200000000030", MarketType.GROUP_BUY_MARKET, OrderStatus.WAIT_REFUND);
        waitRefundOrder.setTotalAmount(new BigDecimal("100.00"));
        waitRefundOrder.setPayAmount(new BigDecimal("80.00"));
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000030")).thenReturn(waitRefundOrder);
        when(paymentClient.doRefundOrder(eq("200000000030"), eq(new BigDecimal("80.00")), anyString())).thenReturn(true);
        when(orderRepository.refundOrder("xfg02", "200000000030")).thenReturn(true);

        TeamRefundSuccessMessage paidMsg = TeamRefundSuccessMessage.builder()
                .type("paid_unformed").userId("xfg02").teamId("t02").activityId(100123L)
                .orderId("gb30").outTradeNo("200000000030").build();
        assertDoesNotThrow(() -> listener.listener(JSON.toJSONString(paidMsg)));

        InOrder inOrder = inOrder(paymentClient, orderRepository);
        inOrder.verify(paymentClient).doRefundOrder(eq("200000000030"), eq(new BigDecimal("80.00")), anyString());
        inOrder.verify(orderRepository).refundOrder("xfg02", "200000000030");

        // 2. 重复投递（订单已 CLOSE）-> 幂等跳过，严禁二次退款
        Order alreadyClosed = buildOrder("xfg02", "200000000031", MarketType.GROUP_BUY_MARKET, OrderStatus.CLOSE);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000031")).thenReturn(alreadyClosed);
        TeamRefundSuccessMessage dupMsg = TeamRefundSuccessMessage.builder()
                .type("paid_formed").userId("xfg02").outTradeNo("200000000031").build();
        assertDoesNotThrow(() -> listener.listener(JSON.toJSONString(dupMsg)));
        verify(paymentClient, never()).doRefundOrder(eq("200000000031"), any(), anyString());

        // 3. 退款渠道返回 false 或抛异常 -> 重抛异常触发 RabbitMQ 重试，严禁置 CLOSE
        Order retryOrder = buildOrder("xfg02", "200000000032", MarketType.GROUP_BUY_MARKET, OrderStatus.WAIT_REFUND);
        retryOrder.setPayAmount(null);
        retryOrder.setTotalAmount(new BigDecimal("66.00"));
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "200000000032")).thenReturn(retryOrder);
        when(paymentClient.doRefundOrder(eq("200000000032"), eq(new BigDecimal("66.00")), anyString()))
                .thenReturn(false)
                .thenThrow(new AlipayApiException("gateway timeout"));

        TeamRefundSuccessMessage retryMsg = TeamRefundSuccessMessage.builder()
                .type("paid_formed").userId("xfg02").outTradeNo("200000000032").build();
        assertThrows(AppException.class, () -> listener.listener(JSON.toJSONString(retryMsg)));
        assertThrows(AppException.class, () -> listener.listener(JSON.toJSONString(retryMsg)));
        verify(orderRepository, never()).refundOrder("xfg02", "200000000032");
    }

    @Test
    public void test_paymentClient_alipayAndMockDualMode() throws Exception {
        // 1. AlipayClient：校验退款请求参数组装与成功/失败/异常透传
        com.alipay.api.AlipayClient sdkClient = mock(com.alipay.api.AlipayClient.class);
        AlipayClient alipayClient = new AlipayClient();
        ReflectionTestUtils.setField(alipayClient, "alipaySdkClient", sdkClient);

        AlipayTradeRefundResponse okResp = new AlipayTradeRefundResponse();
        okResp.setCode("10000");
        okResp.setFundChange("Y");
        AlipayTradeRefundResponse failResp = new AlipayTradeRefundResponse();
        failResp.setCode("40004");
        failResp.setSubCode("ACQ.TRADE_NOT_EXIST");

        when(sdkClient.execute(any(AlipayTradeRefundRequest.class)))
                .thenReturn(okResp)
                .thenReturn(failResp)
                .thenThrow(new AlipayApiException("network error"));

        assertTrue(alipayClient.doRefundOrder("300000000001", new BigDecimal("80.00"), "拼团退单"));
        assertFalse(alipayClient.doRefundOrder("300000000001", new BigDecimal("80.00"), "拼团退单"));
        assertThrows(AlipayApiException.class,
                () -> alipayClient.doRefundOrder("300000000001", new BigDecimal("80.00"), "拼团退单"));

        ArgumentCaptor<AlipayTradeRefundRequest> captor = ArgumentCaptor.forClass(AlipayTradeRefundRequest.class);
        verify(sdkClient, times(3)).execute(captor.capture());
        AlipayTradeRefundModel model = (AlipayTradeRefundModel) captor.getAllValues().get(0).getBizModel();
        assertEquals("300000000001", model.getOutTradeNo());
        assertEquals("80.00", model.getRefundAmount());
        assertEquals("拼团退单", model.getRefundReason());
        assertThrows(IllegalArgumentException.class,
                () -> alipayClient.doRefundOrder(" ", new BigDecimal("10.00"), "bad"));
        assertThrows(IllegalArgumentException.class,
                () -> alipayClient.doRefundOrder("300000000001", BigDecimal.ZERO, "bad"));

        // 2. MockPaymentClient：本地模拟预下单与退款闭环
        MockPaymentClient mockPaymentClient = new MockPaymentClient();
        String mockForm = mockPaymentClient.doPrepayOrder("MyBatisBook", "300000000002", new BigDecimal("80.00"));
        assertTrue(mockForm.contains("300000000002"));
        assertTrue(mockPaymentClient.doRefundOrder("300000000002", new BigDecimal("80.00"), "本地联调退单"));
        assertThrows(IllegalArgumentException.class,
                () -> mockPaymentClient.doRefundOrder("300000000002", new BigDecimal("-1.00"), "bad"));
    }

    @Test
    public void test_mapperRepositoryAndMqTopologyContract() throws Exception {
        // 1. Repository markOrderWaitRefund 映射受影响行数
        IOrderDao mockDao = mock(IOrderDao.class);
        OrderRepository repo = new OrderRepository();
        ReflectionTestUtils.setField(repo, "orderDao", mockDao);
        when(mockDao.markOrderWaitRefund("xfg02", "200000000099")).thenReturn(1).thenReturn(0);
        assertTrue(repo.markOrderWaitRefund("xfg02", "200000000099"));
        assertFalse(repo.markOrderWaitRefund("xfg02", "200000000099"));

        // 2. pay_order_mapper.xml markOrderWaitRefund CAS 契约守卫
        Path xmlPath = resolveModulePath("src/main/resources/mybatis/mapper/pay_order_mapper.xml");
        String xml = new String(Files.readAllBytes(xmlPath), StandardCharsets.UTF_8);
        String waitRefundSql = extractStatement(xml, "markOrderWaitRefund");
        assertTrue(waitRefundSql.contains("status = 'WAIT_REFUND'"), "必须更新为 WAIT_REFUND");
        assertTrue(waitRefundSql.contains("user_id = #{userId}"), "必须校验 user_id 防越权");
        assertTrue(waitRefundSql.contains("order_id = #{orderId}"), "必须按 order_id 定位");
        assertTrue(waitRefundSql.contains("status in ('PAY_SUCCESS', 'MARKET', 'DEAL_DONE')"),
                "必须带已支付旧状态 CAS 守卫，严禁倒退 CLOSE 或覆盖未支付单");

        // 3. application.yml 独立队列拓扑守卫（严禁与拼团侧共用队列抢消息）
        Path ymlPath = resolveModulePath("src/main/resources/application.yml");
        String yml = new String(Files.readAllBytes(ymlPath), StandardCharsets.UTF_8);
        assertTrue(yml.contains("topic_team_refund:"), "必须配置 topic_team_refund 消费者");
        assertTrue(yml.contains("routing_key: topic.team_refund"), "必须绑定 topic.team_refund 路由键");
        assertTrue(yml.contains("queue: s_pay_mall_queue_2_topic_team_refund"),
                "商城必须声明独立退单队列 s_pay_mall_queue_2_topic_team_refund");
        assertFalse(yml.contains("group_buy_market_queue_2_topic_team_refund"),
                "严禁与拼团侧共用 group_buy_market_queue_2_topic_team_refund 队列");

        // 4. 校验独立纯 BO 入参，Service 方法签名不依赖 MQ Message/DTO
        assertNotNull(TeamRefundNotifyBO.builder().type("paid_formed").userId("xfg02").outTradeNo("1").build());
    }

    @Test
    public void test_retrofitConfig_toleratesTeamIdAndUnknownResponseFields() throws Exception {
        ObjectMapper mapper = Retrofit2Config.createLenientObjectMapper();
        String json = "{\"teamId\":\"88442211\",\"orderId\":\"gb_order_01\",\"originalPrice\":100.00,"
                + "\"deductionPrice\":10.00,\"payPrice\":90.00,\"tradeOrderStatus\":0,\"futureExtraField\":\"ok\"}";

        LockMarketPayOrderResponseDTO dto = mapper.readValue(json, LockMarketPayOrderResponseDTO.class);

        assertEquals("88442211", dto.getTeamId());
        assertEquals("gb_order_01", dto.getOrderId());
        assertEquals(new BigDecimal("90.00"), dto.getPayPrice());
        assertEquals(0, dto.getTradeOrderStatus());
    }

    private Order buildOrder(String userId, String orderId, MarketType marketType, OrderStatus status) {
        return Order.builder()
                .id(1L)
                .userId(userId)
                .productId("9890001")
                .productName("MyBatisBook")
                .orderId(orderId)
                .orderTime(new Date())
                .totalAmount(new BigDecimal("100.00"))
                .orderStatus(status)
                .marketType(marketType.getCode())
                .marketDeductionAmount(MarketType.GROUP_BUY_MARKET.equals(marketType)
                        ? new BigDecimal("20.00") : BigDecimal.ZERO)
                .payAmount(MarketType.GROUP_BUY_MARKET.equals(marketType)
                        ? new BigDecimal("80.00") : new BigDecimal("100.00"))
                .build();
    }

    private Path resolveModulePath(String relativePath) {
        Path path = Paths.get(relativePath);
        if (!Files.exists(path)) {
            path = Paths.get("s-pay-mall-service/" + relativePath);
        }
        assertTrue(Files.exists(path), "未找到文件: " + relativePath);
        return path;
    }

    private String extractStatement(String xml, String statementId) {
        Pattern pattern = Pattern.compile(
                "<(select|update)\\s+id=\"" + statementId + "\"[^>]*>(.*?)</\\1>",
                Pattern.DOTALL);
        Matcher matcher = pattern.matcher(xml);
        assertTrue(matcher.find(), "未找到 mapper 语句: " + statementId);
        return matcher.group(2);
    }
}
