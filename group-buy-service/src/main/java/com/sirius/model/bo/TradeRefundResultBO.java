package com.sirius.model.bo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 交易退单处理结果业务对象。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TradeRefundResultBO {

    /** 用户ID */
    private String userId;

    /** 预购订单ID */
    private String orderId;

    /** 拼单组队ID */
    private String teamId;

    /** 退单行为结果 */
    private Behavior behavior;

    @Getter
    @AllArgsConstructor
    @NoArgsConstructor
    public enum Behavior {

        SUCCESS("success", "成功"),
        REPEAT("repeat", "重复"),
        FAIL("fail", "失败"),
        ;

        private String code;
        private String info;
    }

}
