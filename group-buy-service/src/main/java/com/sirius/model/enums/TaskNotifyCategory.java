package com.sirius.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 通知任务业务种类枚举：区分同一拼团下的成团结算与各类退单通知任务。
 */
@Getter
@AllArgsConstructor
public enum TaskNotifyCategory {

    TRADE_SETTLEMENT("trade_settlement", "交易结算"),
    TRADE_UNPAID2REFUND("trade_unpaid2refund", "交易退单-未支付&未成团"),
    TRADE_PAID2REFUND("trade_paid2refund", "交易退单-已支付&未成团"),
    TRADE_PAID_TEAM2REFUND("trade_paid_team2refund", "交易退单-已支付&已成团"),
    ;

    private final String code;
    private final String info;

}
