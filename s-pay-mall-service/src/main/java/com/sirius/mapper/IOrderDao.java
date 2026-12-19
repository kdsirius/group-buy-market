package com.sirius.mapper;

import com.sirius.model.po.PayOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * MyBatis 数据访问接口。
 */
@Mapper
public interface IOrderDao {

    void insert(PayOrder payOrder);

    PayOrder queryUnPayOrder(PayOrder payOrder);

    void updateOrderPayInfo(PayOrder payOrderReq);

    /** @return 受影响行数：1=本次推进，0=订单不在 PAY_WAIT（重复回调） */
    int changeOrderPaySuccess(PayOrder payOrderReq);

    List<String> queryNoPayNotifyOrder();

    List<String> queryTimeoutCloseOrderList();

    /** @Param 显式命名：XML 里的 #{orderId} 靠它对上号 */
    boolean changeOrderClose(@Param("orderId") String orderId);

    /** 查询完整订单快照；不存在返回null。 */
    PayOrder queryOrderByOrderId(@Param("orderId") String orderId);
    /** 只允许已付款的营销单PAY_SUCCESS进入MARKET。 */
    int changeOrderMarketSettlement(@Param("orderId") String orderId);
    /** 普通单从PAY_SUCCESS、营销单从MARKET进入DEAL_DONE。 */
    int changeOrderDealDone(@Param("orderId") String orderId);

    /** 游标分页查询用户订单列表（按主键倒序向旧翻页）。 */
    List<PayOrder> queryUserOrderList(@Param("userId") String userId,
                                      @Param("lastId") Long lastId,
                                      @Param("pageSize") Integer pageSize);

    /** 按用户与订单号联合查询，校验订单归属。 */
    PayOrder queryOrderByUserIdAndOrderId(@Param("userId") String userId,
                                          @Param("orderId") String orderId);

    /** 退单最终关单（带 status != 'CLOSE' CAS 守卫防并发重复成功）。 */
    int refundOrder(@Param("userId") String userId, @Param("orderId") String orderId);

    /** 标记已支付订单进入退单处理中（带已支付旧状态 CAS 守卫，严禁倒退 CLOSE 或覆盖未支付单）。 */
    int markOrderWaitRefund(@Param("userId") String userId, @Param("orderId") String orderId);

}
