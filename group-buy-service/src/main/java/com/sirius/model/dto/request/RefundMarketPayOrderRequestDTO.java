package com.sirius.model.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 营销拼团退单 HTTP 请求传输对象（仅用于 Controller 跨界传输，禁止向策略/仓储层透传）。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RefundMarketPayOrderRequestDTO {

    /** 用户ID */
    private String userId;

    /** 外部交易单号 */
    private String outTradeNo;

    /** 渠道 */
    private String source;

    /** 来源 */
    private String channel;

}
