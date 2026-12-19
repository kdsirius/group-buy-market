package com.sirius.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 订单状态值对象：状态 code 与数据库 status 一一对应。
 */
@Getter
@AllArgsConstructor
public enum OrderStatus {
    CREATE("CREATE", "创建完成"),
    PAY_WAIT("PAY_WAIT", "等待支付"),
    PAY_SUCCESS("PAY_SUCCESS", "支付成功"),
    MARKET("MARKET", "拼团成团，等待模拟履约"),
    DEAL_DONE("DEAL_DONE", "交易完成"),
    WAIT_REFUND("WAIT_REFUND", "退单处理中"),
    CLOSE("CLOSE", "超时关单"),
    ;
    private final String code;
    private final String desc;
}
