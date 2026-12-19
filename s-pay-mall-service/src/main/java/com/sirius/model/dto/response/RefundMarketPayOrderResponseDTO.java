package com.sirius.model.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 调用拼团营销退单接口响应 DTO（仅在 Client 层解包校验）。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RefundMarketPayOrderResponseDTO {

    /** 用户ID */
    private String userId;

    /** 拼团侧预购订单ID */
    private String orderId;

    /** 拼团组队ID */
    private String teamId;

    /** 退单行为状态码：success / repeat / fail */
    private String code;

    /** 退单行为描述 */
    private String info;

}
