package com.sirius.model.bo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 退单策略执行参数业务对象。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TradeRefundOrderBO {

    /** 用户ID */
    private String userId;

    /** 拼单组队ID */
    private String teamId;

    /** 拼团活动ID */
    private Long activityId;

    /** 预购订单ID */
    private String orderId;

    /** 外部交易单号（写入退单 MQ 载荷，供商城侧按单号驱动退款） */
    private String outTradeNo;

}
