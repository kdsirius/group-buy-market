package com.sirius.model.enums;

import com.sirius.common.enums.GroupBuyOrderStatus;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 退单类型枚举策略路由：按「拼团组队状态 × 个人订单明细状态」二维矩阵匹配对应退单策略 Bean。
 */
@Getter
@AllArgsConstructor
public enum RefundType {

    UNPAID_UNLOCK("unpaid_unlock", "unpaid2RefundStrategy", "未支付，未成团") {
        @Override
        public boolean matches(GroupBuyOrderStatus teamStatus, TradeOrderStatus orderStatus) {
            return GroupBuyOrderStatus.progress.equals(teamStatus)
                    && TradeOrderStatus.CREATE.equals(orderStatus);
        }
    },

    PAID_UNFORMED("paid_unformed", "paid2RefundStrategy", "已支付，未成团") {
        @Override
        public boolean matches(GroupBuyOrderStatus teamStatus, TradeOrderStatus orderStatus) {
            return GroupBuyOrderStatus.progress.equals(teamStatus)
                    && TradeOrderStatus.COMPLETE.equals(orderStatus);
        }
    },

    PAID_FORMED("paid_formed", "paidTeam2RefundStrategy", "已支付，已成团") {
        @Override
        public boolean matches(GroupBuyOrderStatus teamStatus, TradeOrderStatus orderStatus) {
            // 完成、完成-含退单两种团状态均支持已支付成员继续退单
            return (GroupBuyOrderStatus.complete.equals(teamStatus)
                    || GroupBuyOrderStatus.COMPLETE_FAIL.equals(teamStatus))
                    && TradeOrderStatus.COMPLETE.equals(orderStatus);
        }
    },
    ;

    /** 退单类型编码 */
    private final String code;

    /** 对应 Spring 策略 Bean 名称 */
    private final String strategy;

    /** 场景说明 */
    private final String info;

    /**
     * 由各个枚举常量通过常量类体自行实现状态组合匹配逻辑，消除外层多分支 if/else。
     */
    public abstract boolean matches(GroupBuyOrderStatus teamStatus, TradeOrderStatus orderStatus);

    /**
     * 根据「团状态 × 明细状态」路由到唯一匹配的退单策略类型；无匹配组合时抛明确业务异常。
     */
    public static RefundType getRefundType(GroupBuyOrderStatus teamStatus, TradeOrderStatus orderStatus) {
        return Arrays.stream(values())
                .filter(type -> type.matches(teamStatus, orderStatus))
                .findFirst()
                .orElseThrow(() -> new AppException(
                        ResponseCode.E0107.getCode(),
                        ResponseCode.E0107.getInfo()
                                + ": teamStatus=" + teamStatus
                                + ", orderStatus=" + orderStatus));
    }

    /**
     * 根据退单类型编码反查枚举（供消费退单 MQ 恢复锁单量时路由策略）。
     */
    public static RefundType getByCode(String code) {
        if (code != null) {
            for (RefundType type : values()) {
                if (type.getCode().equals(code)) {
                    return type;
                }
            }
        }
        throw new AppException(
                ResponseCode.E0107.getCode(),
                ResponseCode.E0107.getInfo() + ": type=" + code);
    }

}
