package com.sirius.model.bo;

import com.sirius.common.enums.GroupBuyOrderStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * 拼团组队业务对象。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class GroupBuyTeamBO {

    /** 拼单组队ID */
    private String teamId;
    /** 活动ID */
    private Long activityId;
    /** 目标数量 */
    private Integer targetCount;
    /** 完成数量 */
    private Integer completeCount;
    /** 锁单数量 */
    private Integer lockCount;
    /** 状态（0-拼单中、1-完成、2-失败） */
    private GroupBuyOrderStatus status;
    /** 开团时保存的团有效开始时间 */
    private Date validStartTime;
    /** 开团时保存的团有效结束时间 */
    private Date validEndTime;
    /** 锁单时约定的完成通知配置。 */
    private NotifyConfigBO notifyConfig;

}
