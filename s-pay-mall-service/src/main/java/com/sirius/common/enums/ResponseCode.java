package com.sirius.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 统一响应码。code 是对外协议：0000 成功，其余失败；
 * 一旦前端/调用方依赖了某个值，就只能增不能改义。
 */
@AllArgsConstructor
@Getter
public enum ResponseCode {
    SUCCESS("0000", "成功"),
    UN_ERROR("0001", "未知失败"),
    ILLEGAL_PARAMETER("0002", "非法参数"),
    NO_LOGIN("0003", "未登录"),
    ;

    private final String code;
    private final String info;
}
