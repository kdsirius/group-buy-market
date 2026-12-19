package com.sirius.controller;

import com.alipay.api.internal.util.AlipaySignature;
import com.sirius.model.Order;
import com.sirius.model.UserOrderPageBO;
import com.sirius.model.dto.request.CreatePayRequestDTO;
import com.sirius.model.dto.request.QueryOrderListRequestDTO;
import com.sirius.model.dto.request.RefundOrderRequestDTO;
import com.sirius.model.dto.response.QueryOrderListResponseDTO;
import com.sirius.model.dto.response.RefundOrderResponseDTO;
import com.sirius.service.order.IOrderService;
import com.sirius.model.dto.request.NotifyRequestDTO;
import com.sirius.model.dto.response.Response;
import com.sirius.model.PayOrderResult;
import com.sirius.model.ShopCart;
import com.sirius.model.enums.MarketType;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 支付宝入口：下单拿表单（本节）+ 回调验签（改状态在 3-6）。
 */
@Slf4j
@RestController
@CrossOrigin("*")
@RequestMapping("/api/v1/alipay/")
public class AliPayController {
    /**
     * 支付宝公钥：只用于验回调签名，与商户私钥是一对中的另一把
     */
    @Value("${alipay.alipay_public_key}")
    private String alipayPublicKey;

    @Resource
    private IOrderService orderService;


    @PostMapping("create_pay_order")
    public Response<String> createPayOrder(@RequestBody CreatePayRequestDTO request) {
        Integer type = request.getMarketType();
        if (StringUtils.isAnyBlank(request.getUserId(), request.getProductId())
                || (type != null && type != 0 && type != 1)
                || (Integer.valueOf(1).equals(type) && request.getActivityId() == null)) {
            return Response.<String>builder()
                    .code(ResponseCode.ILLEGAL_PARAMETER.getCode())
                    .info(ResponseCode.ILLEGAL_PARAMETER.getInfo()).build();
        }
        MarketType marketType = Integer.valueOf(1).equals(type)
                ? MarketType.GROUP_BUY_MARKET : MarketType.NO_MARKET;
        try {
            log.info("下单开始 userId={} productId={} teamId={} activityId={} marketType={}",
                    request.getUserId(), request.getProductId(), request.getTeamId(),
                    request.getActivityId(), type);

            PayOrderResult payOrder = orderService.createOrder(ShopCart.builder()
                    .userId(request.getUserId())
                    .productId(request.getProductId())
                    .teamId(request.getTeamId())
                    .activityId(request.getActivityId())
                    .marketType(marketType)
                    .build());

            log.info("下单完成 orderId={}", payOrder.getOrderId());
            return Response.<String>builder()
                    .code(ResponseCode.SUCCESS.getCode())
                    .info(ResponseCode.SUCCESS.getInfo())
                    .data(payOrder.getPayUrl())
                    .build();

        } catch (AppException e) {
            log.warn("下单被业务规则拒绝 userId={} code={}", request.getUserId(), e.getCode());
            return Response.<String>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        } catch (Exception e) {
            log.error("下单失败 userId={}", request.getUserId(), e);
            return Response.<String>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    @PostMapping("group_buy_notify")
    public String groupBuyNotify(@RequestBody NotifyRequestDTO request) {

        try {
            if (request == null || StringUtils.isBlank(request.getTeamId())) return "error";
            orderService.changeOrderMarketSettlement(request.getOutTradeNoList());
            return "success";
        } catch (Exception e) {
            log.error("成团通知处理失败 teamId={}", request.getTeamId(), e);
            return "error";
        }
    }

    /**
     * 支付宝异步回调：验签 → 判交易状态 → 推进订单并发支付成功事件。
     * 口径：验签及本节业务处理成功才确认，异常不确认，否则支付宝会按退避策略反复重发。
     */
    @PostMapping("alipay_notify_url")
    public String payNotify(HttpServletRequest request) {
        try {
            // 1. 收集全部回调参数
            Map<String, String> params = new HashMap<>();
            request.getParameterMap().forEach((name, values) -> params.put(name, values[0]));

            // 2. 验签：用支付宝公钥校验"这回调真是支付宝发的、内容没被改"
            String sign = params.get("sign");
            String content = AlipaySignature.getSignCheckContentV1(params);
            boolean checkSignature = AlipaySignature.rsa256CheckContent(
                    content, sign, alipayPublicKey, "UTF-8");

            if (!checkSignature) {
                log.error("支付回调验签失败");
                return "false";
            }

            // 3. 通信成功≠交易成功：只推进支付成功的通知，其余留痕放行
            String tradeNo = params.get("out_trade_no");
            if (!"TRADE_SUCCESS".equals(params.get("trade_status"))) {
                log.info("非支付成功通知，留痕不推进 trade_status={} orderId={}",
                        params.get("trade_status"), tradeNo);
                return "success";
            }
            // 4. 推进订单（幂等拦截在仓储里，重复回调安全）
            log.info("回调验签通过，推进订单 orderId={}", tradeNo);
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            format.setLenient(false);
            orderService.changeOrderPaySuccess(tradeNo, format.parse(params.get("gmt_payment")));
            return "success";
        } catch (Exception e) {
            log.error("支付回调处理异常", e);
            return "false";
        }
    }

    /**
     * 游标分页查询用户订单列表（按主键倒序向旧翻页）。
     */
    @PostMapping("query_user_order_list")
    public Response<QueryOrderListResponseDTO> queryUserOrderList(@RequestBody(required = false) QueryOrderListRequestDTO request) {
        if (request == null
                || StringUtils.isBlank(request.getUserId())
                || (request.getLastId() != null && request.getLastId() <= 0)
                || (request.getPageSize() != null && request.getPageSize() <= 0)) {
            return Response.<QueryOrderListResponseDTO>builder()
                    .code(ResponseCode.ILLEGAL_PARAMETER.getCode())
                    .info(ResponseCode.ILLEGAL_PARAMETER.getInfo())
                    .build();
        }
        String userId = request.getUserId().trim();
        try {
            log.info("查询用户订单列表开始 userId={} lastId={} pageSize={}",
                    userId, request.getLastId(), request.getPageSize());

            UserOrderPageBO pageBO = orderService.queryUserOrderList(
                    userId, request.getLastId(), request.getPageSize());
            List<Order> orderList = pageBO.getOrderList() == null
                    ? Collections.emptyList() : pageBO.getOrderList();

            List<QueryOrderListResponseDTO.OrderInfo> orderInfoList = orderList.stream()
                    .map(order -> QueryOrderListResponseDTO.OrderInfo.builder()
                            .id(order.getId())
                            .userId(order.getUserId())
                            .productId(order.getProductId())
                            .productName(order.getProductName())
                            .orderId(order.getOrderId())
                            .orderTime(order.getOrderTime())
                            .totalAmount(order.getTotalAmount())
                            .status(order.getOrderStatus() != null ? order.getOrderStatus().getCode() : null)
                            .payUrl(order.getPayUrl())
                            .marketType(order.getMarketType())
                            .marketDeductionAmount(order.getMarketDeductionAmount())
                            .payAmount(order.getPayAmount())
                            .payTime(order.getPayTime())
                            .build())
                    .collect(Collectors.toList());

            QueryOrderListResponseDTO responseDTO = QueryOrderListResponseDTO.builder()
                    .orderList(orderInfoList)
                    .hasMore(pageBO.isHasMore())
                    .lastId(pageBO.getLastId())
                    .build();

            log.info("查询用户订单列表完成 userId={} count={} hasMore={}",
                    userId, orderInfoList.size(), pageBO.isHasMore());
            return Response.<QueryOrderListResponseDTO>builder()
                    .code(ResponseCode.SUCCESS.getCode())
                    .info(ResponseCode.SUCCESS.getInfo())
                    .data(responseDTO)
                    .build();
        } catch (AppException e) {
            log.warn("查询用户订单列表被业务校验拦截 userId={} code={}", userId, e.getCode());
            return Response.<QueryOrderListResponseDTO>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        } catch (Exception e) {
            log.error("查询用户订单列表失败 userId={}", userId, e);
            return Response.<QueryOrderListResponseDTO>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    /**
     * 用户申请退单（支持普通单本地关单/退款，以及拼团单联动拼团退单与异步 MQ 退款闭环）。
     */
    @PostMapping("refund_order")
    public Response<RefundOrderResponseDTO> refundOrder(@RequestBody(required = false) RefundOrderRequestDTO request) {
        if (request == null || StringUtils.isAnyBlank(request.getUserId(), request.getOrderId())) {
            return Response.<RefundOrderResponseDTO>builder()
                    .code(ResponseCode.ILLEGAL_PARAMETER.getCode())
                    .info(ResponseCode.ILLEGAL_PARAMETER.getInfo())
                    .build();
        }
        String userId = request.getUserId().trim();
        String orderId = request.getOrderId().trim();
        try {
            log.info("用户退单开始 userId={} orderId={}", userId, orderId);

            boolean success = orderService.refundOrder(userId, orderId);
            RefundOrderResponseDTO responseDTO = RefundOrderResponseDTO.builder()
                    .success(success)
                    .orderId(orderId)
                    .message(success ? "退单申请已受理，请刷新查看最新状态" : "退单失败，订单不存在、已关闭/退单处理中或不属于该用户")
                    .build();

            log.info("用户退单完成 userId={} orderId={} success={}", userId, orderId, success);
            return Response.<RefundOrderResponseDTO>builder()
                    .code(ResponseCode.SUCCESS.getCode())
                    .info(ResponseCode.SUCCESS.getInfo())
                    .data(responseDTO)
                    .build();
        } catch (AppException e) {
            log.warn("用户退单被业务校验拦截 userId={} orderId={} code={}", userId, orderId, e.getCode());
            RefundOrderResponseDTO responseDTO = RefundOrderResponseDTO.builder()
                    .success(false)
                    .orderId(orderId)
                    .message(e.getInfo())
                    .build();
            return Response.<RefundOrderResponseDTO>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .data(responseDTO)
                    .build();
        } catch (Exception e) {
            log.error("用户退单失败 userId={} orderId={}", userId, orderId, e);
            RefundOrderResponseDTO responseDTO = RefundOrderResponseDTO.builder()
                    .success(false)
                    .orderId(orderId)
                    .message("退单失败，系统异常")
                    .build();
            return Response.<RefundOrderResponseDTO>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .data(responseDTO)
                    .build();
        }
    }
}
