package com.sirius.model.dto.response;

import lombok.Data;

/** 单笔营销结算结果；有teamId不代表整个团已完成。 */
@Data
public class SettlementMarketPayOrderResponseDTO {
    private String userId;
    private String teamId;
    private Long activityId;
    private String outTradeNo;
}
