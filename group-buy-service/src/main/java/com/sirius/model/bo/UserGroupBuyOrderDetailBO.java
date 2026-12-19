package com.sirius.model.bo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * 用户进行中拼团明细业务对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserGroupBuyOrderDetailBO {
    private String userId;
    private String teamId;
    private Long activityId;
    private Integer targetCount;
    private Integer completeCount;
    private Integer lockCount;
    private Date validStartTime;
    private Date validEndTime;
    // 仅自己的候选保留此字段，不能向其他用户泄漏外部单号。
    private String outTradeNo;
    /** 渠道（超时未支付扫描退单时透传） */
    private String source;
    /** 来源（超时未支付扫描退单时透传） */
    private String channel;
}
