package com.sirius.model.dto.request;

import lombok.Data;

import java.util.List;

/** 拼团成团通知；列表里的外部单号均为商城订单号。 */
@Data
public class NotifyRequestDTO {
    private String teamId;
    private List<String> outTradeNoList;
}
