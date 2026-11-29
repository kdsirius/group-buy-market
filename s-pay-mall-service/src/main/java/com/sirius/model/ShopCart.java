package com.sirius.model;

import com.sirius.model.enums.MarketType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 下单意图；teamId 为空表示开团，价格不由客户端传入。 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ShopCart {
    private String userId;
    private String productId;
    private String teamId;
    private Long activityId;
    private MarketType marketType;
}
