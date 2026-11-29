package com.sirius.service.order.impl;

import com.alibaba.fastjson2.JSON;
import com.sirius.client.IGroupBuyMarketClient;
import com.sirius.client.IPaymentClient;
import com.sirius.client.IProductClient;
import com.sirius.common.exception.AppException;
import com.sirius.model.*;
import com.sirius.model.enums.MarketType;
import com.sirius.model.enums.OrderStatus;
import com.sirius.mq.message.OrderPaySuccessMessage;
import com.sirius.mq.publisher.RabbitMessagePublisher;
import com.sirius.repository.OrderRepository;
import com.sirius.service.order.IOrderService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.RandomStringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

@Service
@Slf4j
public class OrderServiceImpl implements IOrderService {

    private final OrderRepository repository;
    private final IProductClient productClient;
    private final IGroupBuyMarketClient groupBuyMarketClient;
    private final IPaymentClient paymentClient;
    private final RabbitMessagePublisher rabbitMessagePublisher;

    @Value("${spring.rabbitmq.config.producer.topic_order_pay_success.routing_key}")
    private String orderPaySuccessRoutingKey;

    public OrderServiceImpl(OrderRepository repository,
                            IProductClient productClient,
                            IGroupBuyMarketClient groupBuyMarketClient,
                            IPaymentClient paymentClient,
                            RabbitMessagePublisher rabbitMessagePublisher) {
        this.repository = repository;
        this.productClient = productClient;
        this.groupBuyMarketClient = groupBuyMarketClient;
        this.paymentClient = paymentClient;
        this.rabbitMessagePublisher = rabbitMessagePublisher;
    }

    @Override
    public PayOrderResult createOrder(ShopCart cart) throws Exception {
        MarketType type = cart.getMarketType() == null
                ? MarketType.NO_MARKET : cart.getMarketType();

        Order order = repository.queryUnPayOrder(cart);
        if (order != null) {
            if (!type.getCode().equals(order.getMarketType())) {
                throw new AppException("MKT_CONFLICT", "已有不同营销方式的未支付订单，请先处理原订单");
            }
            if (OrderStatus.PAY_WAIT.equals(order.getOrderStatus())) {
                log.info("复用PAY_WAIT订单 orderId={}", order.getOrderId());
                return PayOrderResult.builder()
                        .orderId(order.getOrderId())
                        .payUrl(order.getPayUrl())
                        .build();
            }
            log.info("恢复CREATE订单 orderId={}", order.getOrderId());
        } else {
            Product product = productClient.queryProductByProductId(cart.getProductId());
            order = buildCreateOrder(product);
            order.setMarketType(type.getCode());
            repository.doSaveOrder(cart.getUserId(), product, order);
        }

        MarketPayDiscount discount = null;
        if (MarketType.GROUP_BUY_MARKET.equals(type)) {
            if (order.getPayAmount() != null && order.getMarketDeductionAmount() != null) {
                discount = MarketPayDiscount.builder()
                        .originalPrice(order.getTotalAmount())
                        .deductionPrice(order.getMarketDeductionAmount())
                        .payPrice(order.getPayAmount())
                        .build();
            } else {
                if (cart.getActivityId() == null) {
                    throw new AppException("0002", "拼团下单必须提供活动ID");
                }
                discount = groupBuyMarketClient.lockMarketPayOrder(
                        cart.getUserId(), cart.getTeamId(), cart.getActivityId(),
                        cart.getProductId(), order.getOrderId());
                if (order.getTotalAmount().compareTo(discount.getOriginalPrice()) != 0) {
                    throw new AppException("MKT_PRICE", "商城与拼团的商品原价不一致");
                }
            }
        }

        return prepayOrder(order.getProductName(), order.getOrderId(),
                order.getTotalAmount(), discount);
    }

    private Order buildCreateOrder(Product product) {
        return Order.builder()
                .productId(product.getProductId())
                .productName(product.getProductName())
                .orderId(RandomStringUtils.randomNumeric(12))
                .orderTime(new Date())
                .totalAmount(product.getPrice())
                .orderStatus(OrderStatus.CREATE)
                .build();
    }

    private PayOrderResult prepayOrder(String productName, String orderId,
                                       BigDecimal totalAmount,
                                       MarketPayDiscount discount) throws Exception {
        BigDecimal payAmount = discount == null ? totalAmount : discount.getPayPrice();
        String form = paymentClient.doPrepayOrder(productName, orderId, payAmount);

        PayOrderResult result = new PayOrderResult();
        result.setOrderId(orderId);
        result.setPayUrl(form);
        result.setOrderStatus(OrderStatus.PAY_WAIT);
        result.setMarketType(discount == null ? MarketType.NO_MARKET.getCode()
                : MarketType.GROUP_BUY_MARKET.getCode());
        result.setMarketDeductionAmount(discount == null ? BigDecimal.ZERO
                : discount.getDeductionPrice());
        result.setPayAmount(payAmount);
        repository.updateOrderPayInfo(result);
        return result;
    }

    @Override
    public void changeOrderPaySuccess(String orderId, Date payTime) {
        if (orderId == null || orderId.trim().isEmpty() || payTime == null) {
            throw new AppException("PAY_PARAMETER", "缺少订单号或实际支付时间");
        }
        Order order = repository.queryOrderByOrderId(orderId);
        if (order == null) {
            throw new AppException("PAY_ORDER", "支付订单不存在");
        }

        OrderStatus status = order.getOrderStatus();
        if (status == OrderStatus.MARKET || status == OrderStatus.DEAL_DONE) return;
        if (status != OrderStatus.PAY_WAIT && status != OrderStatus.PAY_SUCCESS) {
            throw new AppException("PAY_STATE", "当前订单状态不可接收支付成功");
        }

        if (MarketType.GROUP_BUY_MARKET.getCode().equals(order.getMarketType())) {
            repository.changeMarketOrderPaySuccess(orderId, payTime);
            groupBuyMarketClient.settlementMarketPayOrder(order.getUserId(), orderId, payTime);
        } else {
            // 首次把 PAY_WAIT 推到 PAY_SUCCESS；若上次发 MQ 失败触发回调重试，此处更新 0 行但不覆盖 pay_time，继续补发 MQ。
            repository.changeOrderPaySuccess(orderId, payTime);
            log.info("普通单支付成功，发送履约MQ orderId={} userId={}", orderId, order.getUserId());
            publishOrderPaySuccess(orderId);
        }
    }

    @Override
    public void changeOrderMarketSettlement(List<String> orderIds) {
        if (orderIds == null || orderIds.isEmpty()
                || orderIds.stream().anyMatch(id -> id == null || id.trim().isEmpty())) {
            throw new AppException("MKT_PARAMETER", "成团订单列表不能为空");
        }

        for (String id : orderIds) {
            Order order = repository.queryOrderByOrderId(id);
            if (order == null || !MarketType.GROUP_BUY_MARKET.getCode()
                    .equals(order.getMarketType())) {
                throw new AppException("MKT_ORDER", "成团列表含不存在或非营销订单");
            }

            OrderStatus status = order.getOrderStatus();
            if (status != OrderStatus.PAY_SUCCESS && status != OrderStatus.MARKET
                    && status != OrderStatus.DEAL_DONE) {
                throw new AppException("MKT_STATE", "成团列表含未支付订单");
            }
        }

        for (String orderId : orderIds) {
            repository.changeOrderMarketSettlement(orderId);
            Order order = repository.queryOrderByOrderId(orderId);
            if (order.getOrderStatus() == OrderStatus.DEAL_DONE) continue;
            if (order.getOrderStatus() != OrderStatus.MARKET) {
                throw new AppException("MKT_STATE", "成团订单未进入MARKET");
            }
            // MARKET可能是上次更新后履约失败留下的，不只在update=1时执行履约。
            log.info("拼团成团，发送履约MQ orderId={} userId={}", orderId, order.getUserId());
            publishOrderPaySuccess(orderId);
        }
    }

    /**
     * 发送订单待履约消息到商城内部交换机，由发货消费者异步推进 DEAL_DONE。
     */
    private void publishOrderPaySuccess(String orderId) {
        OrderPaySuccessMessage message = OrderPaySuccessMessage.builder()
                .orderId(orderId)
                .build();
        rabbitMessagePublisher.publish(orderPaySuccessRoutingKey, JSON.toJSONString(message));
    }

    @Override
    public List<String> queryNoPayNotifyOrder() {
        return repository.queryNoPayNotifyOrder();
    }

    @Override
    public List<String> queryTimeoutCloseOrderList() {
        return repository.queryTimeoutCloseOrderList();
    }

    @Override
    public boolean changeOrderClose(String orderId) {
        return repository.changeOrderClose(orderId);
    }
}
