package com.sirius.service.order;

import com.sirius.model.PayOrderResult;
import com.sirius.model.ShopCart;
import com.sirius.model.TeamRefundNotifyBO;
import com.sirius.model.UserOrderPageBO;

import java.util.Date;
import java.util.List;

public interface IOrderService {
    PayOrderResult createOrder(ShopCart cart) throws Exception;
    void changeOrderPaySuccess(String orderId, Date payTime);
    void changeOrderMarketSettlement(List<String> orderIds);
    List<String> queryNoPayNotifyOrder();
    List<String> queryTimeoutCloseOrderList();
    boolean changeOrderClose(String orderId);

    /**
     * 游标分页查询用户订单列表（按主键倒序）。
     */
    UserOrderPageBO queryUserOrderList(String userId, Long lastId, Integer pageSize);

    /**
     * 用户发起退单（按普通单/拼团单 × 未支付/已支付分流处理，守住归属与状态机 CAS）。
     */
    boolean refundOrder(String userId, String orderId);

    /**
     * 处理拼团服务发来的退单成功 MQ 通知（未支付幂等关单；已支付执行原路退款后再关单）。
     */
    void handleMarketRefundNotify(TeamRefundNotifyBO refundNotify);
}
