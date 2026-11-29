package com.sirius.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 下单营销方式；没有传营销信息的旧页面仍走 NO_MARKET。
 */
@Getter
@AllArgsConstructor
public enum MarketType {

    NO_MARKET(0),
    GROUP_BUY_MARKET(1);

    private final Integer code;

}
