package com.sirius.model.dto.request;

import lombok.Data;

import java.util.Date;

/** 单笔营销结算请求：告诉拼团哪笔外部订单在什么时间付了款。 */
@Data
public class SettlementMarketPayOrderRequestDTO {
    private String userId;
    private String source;
    private String channel;
    /** 商城orderId，不是拼团自己的orderId。 */
    private String outTradeNo;
    /** 可信支付时间；Jackson默认Date写毫秒时间戳，与现有拼团契约配套。 */
    private Date outTradeTime;
}
