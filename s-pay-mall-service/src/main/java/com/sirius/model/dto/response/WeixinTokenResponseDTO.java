package com.sirius.model.dto.response;

import lombok.Data;

/**
 * 微信 access_token 接口响应。
 */
@Data
public class WeixinTokenResponseDTO {
    private String access_token;
    private int expires_in;
    private String errcode;
    private String errmsg;
}
