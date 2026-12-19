package com.sirius.model.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 营销拼团退单 HTTP 响应传输对象。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class RefundMarketPayOrderResponseDTO {

    /** 用户ID */
    private String userId;

    /** 预购订单ID */
    private String orderId;

    /** 拼单组队ID */
    private String teamId;

    /** 退单行为状态码（success / repeat / fail） */
    private String code;

    /** 退单行为状态描述 */
    private String info;

}
