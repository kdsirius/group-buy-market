package com.sirius.model.dto.response;

import lombok.Data;

/** 微信二维码接口响应。 */
@Data
public class WeixinQrCodeResponseDTO {
    private String ticket;
    private Long expire_seconds;
    private String url;
}
