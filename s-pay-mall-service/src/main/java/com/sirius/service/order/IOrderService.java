package com.sirius.service.order;

import com.sirius.model.PayOrderResult;
import com.sirius.model.ShopCart;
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
     * 商城侧本地退单关单（校验归属与状态守卫，47/3-8 再补齐双服务退单与退款闭环）。
     */
    boolean refundOrder(String userId, String orderId);
}
