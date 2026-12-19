package com.sirius.service.order.impl;

import com.alibaba.fastjson2.JSON;
import com.sirius.client.IGroupBuyMarketClient;
import com.sirius.client.IPaymentClient;
import com.sirius.client.IProductClient;
import com.sirius.common.enums.ResponseCode;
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
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

@Service
@Slf4j
public class OrderServiceImpl implements IOrderService {

    /** 订单列表默认每页条数与单次查询上限，防止一次拉爆内存与数据库。 */
    public static final int DEFAULT_PAGE_SIZE = 10;
    public static final int MAX_PAGE_SIZE = 50;

    /** 拼团侧退单 MQ 类型编码常量，与 group-buy-service RefundType 契约严格对齐。 */
    public static final String REFUND_TYPE_UNPAID_UNLOCK = "unpaid_unlock";
    public static final String REFUND_TYPE_PAID_UNFORMED = "paid_unformed";
    public static final String REFUND_TYPE_PAID_FORMED = "paid_formed";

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

    @Override
    public UserOrderPageBO queryUserOrderList(String userId, Long lastId, Integer pageSize) {
        if (StringUtils.isBlank(userId)) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER.getCode(), "用户ID不能为空");
        }
        if (lastId != null && lastId <= 0) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER.getCode(), "游标ID必须大于0");
        }
        if (pageSize != null && pageSize <= 0) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER.getCode(), "每页条数必须大于0");
        }

        int effectivePageSize = pageSize == null ? DEFAULT_PAGE_SIZE : Math.min(pageSize, MAX_PAGE_SIZE);
        // 多查询 1 条探路判断是否还有更多历史订单，避免额外 count(*) 全表扫描。
        List<Order> queriedOrders = repository.queryUserOrderList(userId, lastId, effectivePageSize + 1);
        if (queriedOrders == null) {
            queriedOrders = Collections.emptyList();
        }

        boolean hasMore = queriedOrders.size() > effectivePageSize;
        List<Order> pageOrders = hasMore
                ? new ArrayList<>(queriedOrders.subList(0, effectivePageSize))
                : new ArrayList<>(queriedOrders);
        Long nextLastId = pageOrders.isEmpty() ? null : pageOrders.get(pageOrders.size() - 1).getId();

        return UserOrderPageBO.builder()
                .orderList(pageOrders)
                .hasMore(hasMore)
                .lastId(nextLastId)
                .build();
    }

    @Override
    public boolean refundOrder(String userId, String orderId) {
        if (StringUtils.isAnyBlank(userId, orderId)) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER.getCode(), "用户ID和订单号不能为空");
        }

        // 1. 按 (userId, orderId) 联合校验归属，防止水平越权操作他人订单。
        Order order = repository.queryOrderByUserIdAndOrderId(userId, orderId);
        if (order == null) {
            log.warn("退单失败，订单不存在或不属于该用户 userId={} orderId={}", userId, orderId);
            return false;
        }

        // 2. 终态 CLOSE 与处理中态 WAIT_REFUND 均禁止重复发起退单。
        OrderStatus status = order.getOrderStatus();
        if (OrderStatus.CLOSE.equals(status) || OrderStatus.WAIT_REFUND.equals(status)) {
            log.warn("退单失败，当前状态不允许重复退单 userId={} orderId={} status={}", userId, orderId, status);
            return false;
        }

        boolean isGroupBuy = MarketType.GROUP_BUY_MARKET.getCode().equals(order.getMarketType());
        boolean isUnpaid = OrderStatus.CREATE.equals(status) || OrderStatus.PAY_WAIT.equals(status);

        // 3. 拼团单：先通知拼团服务退单（兼容 success/repeat，失败抛异常不改动本地状态）
        if (isGroupBuy) {
            groupBuyMarketClient.refundMarketPayOrder(userId, orderId);
            if (isUnpaid) {
                boolean closed = repository.refundOrder(userId, orderId);
                if (closed) {
                    log.info("拼团未支付单退单关单成功 userId={} orderId={} prevStatus={}", userId, orderId, status);
                    return true;
                }
                Order latest = repository.queryOrderByUserIdAndOrderId(userId, orderId);
                return latest != null && OrderStatus.CLOSE.equals(latest.getOrderStatus());
            }

            // 已支付拼团单：带已支付旧状态 CAS 推进 WAIT_REFUND；若极速 MQ 已先退款置 CLOSE，绝不倒退状态。
            boolean marked = repository.markOrderWaitRefund(userId, orderId);
            if (marked) {
                log.info("拼团已支付单进入退单处理中 userId={} orderId={} prevStatus={}", userId, orderId, status);
                return true;
            }
            Order latest = repository.queryOrderByUserIdAndOrderId(userId, orderId);
            if (latest != null && (OrderStatus.CLOSE.equals(latest.getOrderStatus())
                    || OrderStatus.WAIT_REFUND.equals(latest.getOrderStatus()))) {
                log.info("拼团已支付单退单已被异步闭环或受理 userId={} orderId={} latestStatus={}",
                        userId, orderId, latest.getOrderStatus());
                return true;
            }
            log.warn("拼团已支付单标记退单处理中未命中CAS userId={} orderId={}", userId, orderId);
            return false;
        }

        // 4. 普通未支付单：不调拼团、不调退款，直接本地 CAS 置 CLOSE。
        if (isUnpaid) {
            boolean closed = repository.refundOrder(userId, orderId);
            if (closed) {
                log.info("普通未支付单退单关单成功 userId={} orderId={} prevStatus={}", userId, orderId, status);
            } else {
                log.warn("普通未支付单退单未更新记录（可能已被并发关闭） userId={} orderId={}", userId, orderId);
            }
            return closed;
        }

        // 5. 普通已支付单：不调拼团；先 CAS 抢占 WAIT_REFUND 防并发双退 → 渠道退款 → 成功后再置 CLOSE。
        boolean marked = repository.markOrderWaitRefund(userId, orderId);
        if (!marked) {
            log.warn("普通已支付单退单CAS抢占WAIT_REFUND失败（可能已并发处理） userId={} orderId={}", userId, orderId);
            return false;
        }
        BigDecimal refundAmount = resolveRefundAmount(order);
        if (refundAmount == null || refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new AppException("REFUND_AMOUNT", "订单实付金额异常，无法发起退款");
        }
        executePaymentRefund(order.getOrderId(), refundAmount, "普通订单用户退单");
        repository.refundOrder(userId, orderId);
        log.info("普通已支付单退款并关单成功 userId={} orderId={} refundAmount={}",
                userId, orderId, refundAmount.toPlainString());
        return true;
    }

    @Override
    public void handleMarketRefundNotify(TeamRefundNotifyBO refundNotify) {
        if (refundNotify == null
                || StringUtils.isAnyBlank(refundNotify.getType(), refundNotify.getUserId(), refundNotify.getOutTradeNo())) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER.getCode(), "拼团退单MQ通知缺少必填参数");
        }

        String type = refundNotify.getType().trim();
        String userId = refundNotify.getUserId().trim();
        String orderId = refundNotify.getOutTradeNo().trim();

        if (REFUND_TYPE_UNPAID_UNLOCK.equals(type)) {
            handleUnpaidMarketRefundNotify(userId, orderId);
            return;
        }
        if (REFUND_TYPE_PAID_UNFORMED.equals(type) || REFUND_TYPE_PAID_FORMED.equals(type)) {
            handlePaidMarketRefundNotify(type, userId, orderId);
            return;
        }
        throw new AppException(ResponseCode.ILLEGAL_PARAMETER.getCode(), "不支持的拼团退单类型：" + type);
    }

    private void handleUnpaidMarketRefundNotify(String userId, String orderId) {
        Order order = repository.queryOrderByUserIdAndOrderId(userId, orderId);
        if (order == null) {
            log.warn("收到未支付退单MQ，但商城查无此单，跳过 userId={} orderId={}", userId, orderId);
            return;
        }
        OrderStatus status = order.getOrderStatus();
        if (OrderStatus.CLOSE.equals(status)) {
            log.info("未支付退单MQ幂等跳过（订单已关闭） userId={} orderId={}", userId, orderId);
            return;
        }
        if (OrderStatus.CREATE.equals(status) || OrderStatus.PAY_WAIT.equals(status)) {
            boolean closed = repository.refundOrder(userId, orderId);
            log.info("未支付退单MQ关单完成（不触发资金退款） userId={} orderId={} closed={}", userId, orderId, closed);
            return;
        }
        log.error("未支付退单MQ与商城已支付订单状态冲突，告警跳过不误关 userId={} orderId={} status={}",
                userId, orderId, status);
    }

    private void handlePaidMarketRefundNotify(String type, String userId, String orderId) {
        Order order = repository.queryOrderByUserIdAndOrderId(userId, orderId);
        if (order == null) {
            log.warn("收到已支付退单MQ，但商城查无此单，跳过 type={} userId={} orderId={}", type, userId, orderId);
            return;
        }
        OrderStatus status = order.getOrderStatus();
        if (OrderStatus.CLOSE.equals(status)) {
            log.info("已支付退单MQ幂等跳过（订单已退款关闭，防止重复退款） type={} userId={} orderId={}",
                    type, userId, orderId);
            return;
        }
        if (OrderStatus.CREATE.equals(status) || OrderStatus.PAY_WAIT.equals(status)) {
            log.error("已支付退单MQ命中商城未支付订单，告警跳过不退款 type={} userId={} orderId={} status={}",
                    type, userId, orderId, status);
            return;
        }

        BigDecimal refundAmount = resolveRefundAmount(order);
        if (refundAmount == null || refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            log.error("已支付退单MQ对应订单实付金额异常，告警跳过 type={} userId={} orderId={} amount={}",
                    type, userId, orderId, refundAmount);
            return;
        }

        executePaymentRefund(order.getOrderId(), refundAmount, "拼团交易退单(" + type + ")");
        boolean closed = repository.refundOrder(userId, order.getOrderId());
        log.info("已支付退单MQ退款并关单完成 type={} userId={} orderId={} refundAmount={} closed={}",
                type, userId, order.getOrderId(), refundAmount.toPlainString(), closed);
    }

    private BigDecimal resolveRefundAmount(Order order) {
        return order.getPayAmount() != null ? order.getPayAmount() : order.getTotalAmount();
    }

    private void executePaymentRefund(String orderId, BigDecimal refundAmount, String refundReason) {
        try {
            boolean success = paymentClient.doRefundOrder(orderId, refundAmount, refundReason);
            if (!success) {
                throw new AppException("REFUND_FAILED", "支付渠道退款未成功，请稍后重试");
            }
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new AppException("REFUND_ERROR", "支付渠道退款调用异常：" + e.getMessage(), e);
        }
    }
}
