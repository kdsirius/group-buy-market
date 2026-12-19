package com.sirius.repository;

import com.sirius.mapper.IOrderDao;
import com.sirius.model.Order;
import com.sirius.model.PayOrderResult;
import com.sirius.model.Product;
import com.sirius.model.ShopCart;
import com.sirius.model.enums.OrderStatus;
import com.sirius.model.po.PayOrder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 订单与 PO 转换、条件状态持久化。
 */
@Slf4j
@Repository
public class OrderRepository {
    @Resource
    private IOrderDao orderDao;

    public void doSaveOrder(String userId, Product product, Order order) {
        PayOrder po = new PayOrder();
        po.setUserId(userId);
        po.setProductId(product.getProductId());
        po.setProductName(product.getProductName());
        po.setOrderId(order.getOrderId());
        po.setOrderTime(order.getOrderTime());
        po.setTotalAmount(order.getTotalAmount());
        po.setStatus(order.getOrderStatus().getCode());
        po.setMarketType(order.getMarketType());

        orderDao.insert(po);
    }

    public Order queryUnPayOrder(ShopCart cart) {
        PayOrder po = new PayOrder();
        po.setUserId(cart.getUserId());
        po.setProductId(cart.getProductId());
        PayOrder result = orderDao.queryUnPayOrder(po);
        if (result == null) return null;
        return Order.builder()
                .productId(result.getProductId())
                .productName(result.getProductName())
                .orderId(result.getOrderId())
                .orderStatus(OrderStatus.valueOf(result.getStatus()))
                .orderTime(result.getOrderTime())
                .totalAmount(result.getTotalAmount())
                .payUrl(result.getPayUrl())
                .marketType(result.getMarketType())
                .marketDeductionAmount(result.getMarketDeductionAmount())
                .payAmount(result.getPayAmount())
                .build();
    }

    public void updateOrderPayInfo(PayOrderResult payOrderResult) {
        PayOrder payOrderReq = PayOrder.builder()
                .orderId(payOrderResult.getOrderId())
                .status(payOrderResult.getOrderStatus().getCode())
                .payUrl(payOrderResult.getPayUrl())
                .marketType(payOrderResult.getMarketType())
                .marketDeductionAmount(payOrderResult.getMarketDeductionAmount())
                .payAmount(payOrderResult.getPayAmount())
                .build();
        orderDao.updateOrderPayInfo(payOrderReq);
    }

    public boolean changeOrderPaySuccess(String orderId, Date payTime) {
        PayOrder payOrderReq = PayOrder.builder()
                .orderId(orderId)
                .status(OrderStatus.PAY_SUCCESS.getCode())
                .payTime(payTime)
                .build();

        return orderDao.changeOrderPaySuccess(payOrderReq) > 0;
    }

    public void changeMarketOrderPaySuccess(String orderId, Date payTime) {
        // 重复通知更新0行，不覆盖首次支付时间。
        PayOrder req = PayOrder.builder()
                .orderId(orderId)
                .payTime(payTime)
                .status(OrderStatus.PAY_SUCCESS.getCode())
                .build();
        orderDao.changeOrderPaySuccess(req);
    }

    public Order queryOrderByOrderId(String orderId) {
        PayOrder po = orderDao.queryOrderByOrderId(orderId);
        if (po == null) return null;
        return Order.builder()
                .userId(po.getUserId()).productId(po.getProductId())
                .productName(po.getProductName()).orderId(po.getOrderId())
                .orderTime(po.getOrderTime()).totalAmount(po.getTotalAmount())
                .orderStatus(OrderStatus.valueOf(po.getStatus()))
                .payUrl(po.getPayUrl()).marketType(po.getMarketType())
                .marketDeductionAmount(po.getMarketDeductionAmount())
                .payAmount(po.getPayAmount())
                .build();
    }

    public void changeOrderMarketSettlement(String orderId) {
        orderDao.changeOrderMarketSettlement(orderId);
    }

    public List<String> queryNoPayNotifyOrder() {
        return orderDao.queryNoPayNotifyOrder();
    }

    public List<String> queryTimeoutCloseOrderList() {
        return orderDao.queryTimeoutCloseOrderList();
    }

    public boolean changeOrderClose(String orderId) {
        return orderDao.changeOrderClose(orderId);
    }

    public List<Order> queryUserOrderList(String userId, Long lastId, Integer pageSize) {
        List<PayOrder> payOrderList = orderDao.queryUserOrderList(userId, lastId, pageSize);
        if (payOrderList == null || payOrderList.isEmpty()) {
            return new ArrayList<>();
        }
        return payOrderList.stream().map(this::toOrder).collect(Collectors.toList());
    }

    public Order queryOrderByUserIdAndOrderId(String userId, String orderId) {
        PayOrder po = orderDao.queryOrderByUserIdAndOrderId(userId, orderId);
        if (po == null) {
            return null;
        }
        return toOrder(po);
    }

    public boolean refundOrder(String userId, String orderId) {
        return orderDao.refundOrder(userId, orderId) > 0;
    }

    public boolean markOrderWaitRefund(String userId, String orderId) {
        return orderDao.markOrderWaitRefund(userId, orderId) > 0;
    }

    private Order toOrder(PayOrder po) {
        return Order.builder()
                .id(po.getId())
                .userId(po.getUserId())
                .productId(po.getProductId())
                .productName(po.getProductName())
                .orderId(po.getOrderId())
                .orderTime(po.getOrderTime())
                .totalAmount(po.getTotalAmount())
                .orderStatus(po.getStatus() != null ? OrderStatus.valueOf(po.getStatus()) : null)
                .payUrl(po.getPayUrl())
                .payTime(po.getPayTime())
                .marketType(po.getMarketType())
                .marketDeductionAmount(po.getMarketDeductionAmount())
                .payAmount(po.getPayAmount())
                .build();
    }
}
