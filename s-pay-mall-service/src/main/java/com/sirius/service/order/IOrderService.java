package com.sirius.service.order;

import com.sirius.model.PayOrderResult;
import com.sirius.model.ShopCart;

import java.util.Date;
import java.util.List;

public interface IOrderService {
    PayOrderResult createOrder(ShopCart cart) throws Exception;
    void changeOrderPaySuccess(String orderId, Date payTime);
    void changeOrderMarketSettlement(List<String> orderIds);
    List<String> queryNoPayNotifyOrder();
    List<String> queryTimeoutCloseOrderList();
    boolean changeOrderClose(String orderId);
}
