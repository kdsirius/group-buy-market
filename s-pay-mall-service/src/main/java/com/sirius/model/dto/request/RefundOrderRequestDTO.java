package com.sirius.model.dto.request;

import lombok.Data;

/**
 * 用户退单请求 DTO。
 */
@Data
public class RefundOrderRequestDTO {

    /** 用户 ID */
    private String userId;

    /** 商城业务订单号 */
    private String orderId;

}
