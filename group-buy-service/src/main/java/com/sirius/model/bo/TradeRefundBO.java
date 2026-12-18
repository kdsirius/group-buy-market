package com.sirius.model.bo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 交易退单请求业务对象（供服务层内部与多入口调用，不耦合外部 HTTP 协议）。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TradeRefundBO {

    /** 用户ID */
    private String userId;

    /** 外部交易单号 */
    private String outTradeNo;

    /** 渠道 */
    private String source;

    /** 来源 */
    private String channel;

}
