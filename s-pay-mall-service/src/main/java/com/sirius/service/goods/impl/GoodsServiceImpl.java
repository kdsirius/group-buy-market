package com.sirius.service.goods.impl;

import com.sirius.mapper.IOrderDao;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;

/** 模拟履约：这里只推进订单，不实际调用物流或为账户充值。 */
@Slf4j
@Service
public class GoodsServiceImpl implements com.sirius.service.goods.IGoodsService {
    @Resource
    private IOrderDao orderDao;
    public void changeOrderDealDone(String orderId) {
        int updated = orderDao.changeOrderDealDone(orderId);
        log.info("模拟履约结果 orderId={} updated={}", orderId, updated);
    }
}
