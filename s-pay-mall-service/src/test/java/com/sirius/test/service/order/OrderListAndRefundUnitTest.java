package com.sirius.test.service.order;

import com.sirius.client.IGroupBuyMarketClient;
import com.sirius.client.IPaymentClient;
import com.sirius.client.IProductClient;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import com.sirius.controller.AliPayController;
import com.sirius.mapper.IOrderDao;
import com.sirius.model.Order;
import com.sirius.model.UserOrderPageBO;
import com.sirius.model.dto.request.QueryOrderListRequestDTO;
import com.sirius.model.dto.request.RefundOrderRequestDTO;
import com.sirius.model.dto.response.QueryOrderListResponseDTO;
import com.sirius.model.dto.response.RefundOrderResponseDTO;
import com.sirius.model.dto.response.Response;
import com.sirius.model.enums.OrderStatus;
import com.sirius.model.po.PayOrder;
import com.sirius.mq.publisher.RabbitMessagePublisher;
import com.sirius.repository.OrderRepository;
import com.sirius.service.order.IOrderService;
import com.sirius.service.order.impl.OrderServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 46 / 3-7 商城用户订单列表游标分页与本地退单纯内存单测（零外部依赖）。
 */
@ExtendWith(MockitoExtension.class)
public class OrderListAndRefundUnitTest {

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
    public void test_queryUserOrderList_firstPageHasMore() {
        Order o3 = buildOrder(30L, "xfg02", "100000000003", OrderStatus.PAY_SUCCESS);
        Order o2 = buildOrder(20L, "xfg02", "100000000002", OrderStatus.PAY_WAIT);
        Order o1 = buildOrder(10L, "xfg02", "100000000001", OrderStatus.DEAL_DONE);

        when(orderRepository.queryUserOrderList("xfg02", null, 3))
                .thenReturn(Arrays.asList(o3, o2, o1));

        UserOrderPageBO page = orderService.queryUserOrderList("xfg02", null, 2);

        assertNotNull(page);
        assertTrue(page.isHasMore());
        assertEquals(2, page.getOrderList().size());
        assertEquals(30L, page.getOrderList().get(0).getId());
        assertEquals(20L, page.getOrderList().get(1).getId());
        assertEquals(20L, page.getLastId());
        verify(orderRepository).queryUserOrderList("xfg02", null, 3);
    }

    @Test
    public void test_queryUserOrderList_lastPageAndEmpty() {
        Order o1 = buildOrder(10L, "xfg02", "100000000001", OrderStatus.DEAL_DONE);
        when(orderRepository.queryUserOrderList("xfg02", 20L, 3))
                .thenReturn(Collections.singletonList(o1));

        UserOrderPageBO lastPage = orderService.queryUserOrderList("xfg02", 20L, 2);
        assertFalse(lastPage.isHasMore());
        assertEquals(1, lastPage.getOrderList().size());
        assertEquals(10L, lastPage.getLastId());

        when(orderRepository.queryUserOrderList("xfg02", 10L, 3))
                .thenReturn(Collections.emptyList());

        UserOrderPageBO emptyPage = orderService.queryUserOrderList("xfg02", 10L, 2);
        assertFalse(emptyPage.isHasMore());
        assertTrue(emptyPage.getOrderList().isEmpty());
        assertNull(emptyPage.getLastId());
    }

    @Test
    public void test_queryUserOrderList_pageSizeDefaultAndMaxCap() {
        when(orderRepository.queryUserOrderList("xfg02", null, OrderServiceImpl.DEFAULT_PAGE_SIZE + 1))
                .thenReturn(Collections.emptyList());
        when(orderRepository.queryUserOrderList("xfg02", 100L, OrderServiceImpl.MAX_PAGE_SIZE + 1))
                .thenReturn(Collections.emptyList());

        orderService.queryUserOrderList("xfg02", null, null);
        orderService.queryUserOrderList("xfg02", 100L, 999);

        verify(orderRepository).queryUserOrderList("xfg02", null, 11);
        verify(orderRepository).queryUserOrderList("xfg02", 100L, 51);
        assertThrows(AppException.class, () -> orderService.queryUserOrderList(" ", null, 10));
        assertThrows(AppException.class, () -> orderService.queryUserOrderList("xfg02", 0L, 10));
        assertThrows(AppException.class, () -> orderService.queryUserOrderList("xfg02", null, 0));
    }

    @Test
    public void test_refundOrder_notFoundOrNotOwner_rejected() {
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "999999999999"))
                .thenReturn(null);

        boolean result = orderService.refundOrder("xfg02", "999999999999");

        assertFalse(result);
        verify(orderRepository, never()).refundOrder(anyString(), anyString());
    }

    @Test
    public void test_refundOrder_alreadyClosed_rejected() {
        Order closedOrder = buildOrder(11L, "xfg02", "100000000011", OrderStatus.CLOSE);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "100000000011"))
                .thenReturn(closedOrder);

        boolean result = orderService.refundOrder("xfg02", "100000000011");

        assertFalse(result);
        verify(orderRepository, never()).refundOrder(anyString(), anyString());
    }

    @Test
    public void test_refundOrder_validStatusesAndCasRace_noCrossServiceCall() {
        Order unpaidNormalOrder = buildOrder(12L, "xfg02", "100000000012", OrderStatus.PAY_WAIT);
        when(orderRepository.queryOrderByUserIdAndOrderId("xfg02", "100000000012"))
                .thenReturn(unpaidNormalOrder);
        when(orderRepository.refundOrder("xfg02", "100000000012"))
                .thenReturn(true)
                .thenReturn(false);

        assertTrue(orderService.refundOrder("xfg02", "100000000012"));
        assertFalse(orderService.refundOrder("xfg02", "100000000012"));

        verify(orderRepository, times(2)).refundOrder("xfg02", "100000000012");
        verifyNoInteractions(groupBuyMarketClient, paymentClient, rabbitMessagePublisher);
    }

    @Test
    public void test_controller_queryUserOrderList_validationMappingAndError() {
        IOrderService mockService = mock(IOrderService.class);
        AliPayController controller = new AliPayController();
        ReflectionTestUtils.setField(controller, "orderService", mockService);

        // 1. 非法参数拦截（空体、空 userId、非法 lastId/pageSize）
        assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), controller.queryUserOrderList(null).getCode());

        QueryOrderListRequestDTO blankUserReq = new QueryOrderListRequestDTO();
        blankUserReq.setUserId("  ");
        assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), controller.queryUserOrderList(blankUserReq).getCode());

        QueryOrderListRequestDTO badCursorReq = new QueryOrderListRequestDTO();
        badCursorReq.setUserId("xfg02");
        badCursorReq.setLastId(0L);
        assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), controller.queryUserOrderList(badCursorReq).getCode());

        QueryOrderListRequestDTO badSizeReq = new QueryOrderListRequestDTO();
        badSizeReq.setUserId("xfg02");
        badSizeReq.setPageSize(-5);
        assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), controller.queryUserOrderList(badSizeReq).getCode());

        verifyNoInteractions(mockService);

        // 2. 正常 BO -> DTO 映射
        Date now = new Date();
        Order order = buildOrder(88L, "xfg02", "100000000088", OrderStatus.MARKET);
        order.setPayTime(now);
        order.setMarketType(1);
        order.setMarketDeductionAmount(new BigDecimal("20.00"));
        order.setPayAmount(new BigDecimal("80.00"));

        when(mockService.queryUserOrderList("xfg02", null, 10))
                .thenReturn(UserOrderPageBO.builder()
                        .orderList(Collections.singletonList(order))
                        .hasMore(true)
                        .lastId(88L)
                        .build());

        QueryOrderListRequestDTO okReq = new QueryOrderListRequestDTO();
        okReq.setUserId(" xfg02 ");
        okReq.setPageSize(10);
        Response<QueryOrderListResponseDTO> okResp = controller.queryUserOrderList(okReq);

        assertEquals(ResponseCode.SUCCESS.getCode(), okResp.getCode());
        assertNotNull(okResp.getData());
        assertTrue(okResp.getData().getHasMore());
        assertEquals(88L, okResp.getData().getLastId());
        assertEquals(1, okResp.getData().getOrderList().size());
        QueryOrderListResponseDTO.OrderInfo item = okResp.getData().getOrderList().get(0);
        assertEquals("MARKET", item.getStatus());
        assertEquals(new BigDecimal("80.00"), item.getPayAmount());
        assertEquals(now, item.getPayTime());

        // 3. 系统异常兜底 0001
        when(mockService.queryUserOrderList("xfg02", 88L, 10))
                .thenThrow(new RuntimeException("db timeout"));
        QueryOrderListRequestDTO errReq = new QueryOrderListRequestDTO();
        errReq.setUserId("xfg02");
        errReq.setLastId(88L);
        errReq.setPageSize(10);
        assertEquals(ResponseCode.UN_ERROR.getCode(), controller.queryUserOrderList(errReq).getCode());
    }

    @Test
    public void test_controller_refundOrder_validationSuccessFailAndError() {
        IOrderService mockService = mock(IOrderService.class);
        AliPayController controller = new AliPayController();
        ReflectionTestUtils.setField(controller, "orderService", mockService);

        // 1. 非法参数拦截
        assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), controller.refundOrder(null).getCode());
        RefundOrderRequestDTO missingOrderReq = new RefundOrderRequestDTO();
        missingOrderReq.setUserId("xfg02");
        missingOrderReq.setOrderId(" ");
        assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), controller.refundOrder(missingOrderReq).getCode());
        verifyNoInteractions(mockService);

        // 2. 退单成功
        when(mockService.refundOrder("xfg02", "100000000001")).thenReturn(true);
        RefundOrderRequestDTO okReq = new RefundOrderRequestDTO();
        okReq.setUserId(" xfg02 ");
        okReq.setOrderId(" 100000000001 ");
        Response<RefundOrderResponseDTO> okResp = controller.refundOrder(okReq);
        assertEquals(ResponseCode.SUCCESS.getCode(), okResp.getCode());
        assertTrue(okResp.getData().getSuccess());
        assertEquals("100000000001", okResp.getData().getOrderId());

        // 3. 退单业务失败（外层 0000 + 内层 success=false）
        when(mockService.refundOrder("xfg02", "100000000002")).thenReturn(false);
        RefundOrderRequestDTO failReq = new RefundOrderRequestDTO();
        failReq.setUserId("xfg02");
        failReq.setOrderId("100000000002");
        Response<RefundOrderResponseDTO> failResp = controller.refundOrder(failReq);
        assertEquals(ResponseCode.SUCCESS.getCode(), failResp.getCode());
        assertFalse(failResp.getData().getSuccess());

        // 4. 系统异常（外层 0001 + 内层 success=false）
        when(mockService.refundOrder("xfg02", "100000000003")).thenThrow(new RuntimeException("boom"));
        RefundOrderRequestDTO errReq = new RefundOrderRequestDTO();
        errReq.setUserId("xfg02");
        errReq.setOrderId("100000000003");
        Response<RefundOrderResponseDTO> errResp = controller.refundOrder(errReq);
        assertEquals(ResponseCode.UN_ERROR.getCode(), errResp.getCode());
        assertFalse(errResp.getData().getSuccess());
    }

    @Test
    public void test_repositoryMappingAndMapperSqlContract() throws Exception {
        // 1. OrderRepository 映射与受影响行数转换
        IOrderDao mockDao = mock(IOrderDao.class);
        OrderRepository repo = new OrderRepository();
        ReflectionTestUtils.setField(repo, "orderDao", mockDao);

        Date orderTime = new Date(1700000000000L);
        Date payTime = new Date(1700000060000L);
        PayOrder po = PayOrder.builder()
                .id(55L)
                .userId("xfg02")
                .productId("9890001")
                .productName("MyBatisBook")
                .orderId("100000000055")
                .orderTime(orderTime)
                .payTime(payTime)
                .totalAmount(new BigDecimal("100.00"))
                .marketType(1)
                .marketDeductionAmount(new BigDecimal("20.00"))
                .payAmount(new BigDecimal("80.00"))
                .status("PAY_SUCCESS")
                .build();

        when(mockDao.queryUserOrderList("xfg02", null, 11)).thenReturn(Collections.singletonList(po));
        when(mockDao.queryUserOrderList("xfg02", 1L, 11)).thenReturn(null);
        when(mockDao.refundOrder("xfg02", "100000000055")).thenReturn(1).thenReturn(0);

        List<Order> orders = repo.queryUserOrderList("xfg02", null, 11);
        assertEquals(1, orders.size());
        assertEquals(55L, orders.get(0).getId());
        assertEquals(OrderStatus.PAY_SUCCESS, orders.get(0).getOrderStatus());
        assertEquals(payTime, orders.get(0).getPayTime());
        assertTrue(repo.queryUserOrderList("xfg02", 1L, 11).isEmpty());
        assertTrue(repo.refundOrder("xfg02", "100000000055"));
        assertFalse(repo.refundOrder("xfg02", "100000000055"));

        // 2. pay_order_mapper.xml SQL 契约静态守卫
        Path xmlPath = Paths.get("src/main/resources/mybatis/mapper/pay_order_mapper.xml");
        if (!Files.exists(xmlPath)) {
            xmlPath = Paths.get("s-pay-mall-service/src/main/resources/mybatis/mapper/pay_order_mapper.xml");
        }
        String xml = new String(Files.readAllBytes(xmlPath), StandardCharsets.UTF_8);

        String queryListSql = extractStatement(xml, "queryUserOrderList");
        assertTrue(queryListSql.contains("user_id = #{userId}"), "订单列表必须按用户隔离");
        assertTrue(queryListSql.contains("id &lt; #{lastId}"), "游标分页必须按 id < lastId 倒序向旧翻页");
        assertTrue(queryListSql.toLowerCase().contains("order by id desc"), "订单列表必须按 id desc 最新在前");
        assertTrue(queryListSql.toLowerCase().contains("limit #{pagesize}"), "订单列表必须带 limit 分页");

        String refundSql = extractStatement(xml, "refundOrder");
        assertTrue(refundSql.contains("user_id = #{userId}"), "退单必须校验 user_id 防越权");
        assertTrue(refundSql.contains("order_id = #{orderId}"), "退单必须按 order_id 定位");
        assertTrue(refundSql.contains("status != 'CLOSE'"), "退单 SQL 必须带 status != 'CLOSE' CAS 守卫");
    }

    private Order buildOrder(Long id, String userId, String orderId, OrderStatus status) {
        return Order.builder()
                .id(id)
                .userId(userId)
                .productId("9890001")
                .productName("MyBatisBook")
                .orderId(orderId)
                .orderTime(new Date())
                .totalAmount(new BigDecimal("100.00"))
                .orderStatus(status)
                .marketType(0)
                .marketDeductionAmount(BigDecimal.ZERO)
                .payAmount(new BigDecimal("100.00"))
                .build();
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
