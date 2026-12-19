package com.sirius.model.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户退单响应 DTO。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RefundOrderResponseDTO {

    /** 退单是否成功 */
    private Boolean success;

    /** 结果提示信息 */
    private String message;

    /** 商城业务订单号 */
    private String orderId;

}
