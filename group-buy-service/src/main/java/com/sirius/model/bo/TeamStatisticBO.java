package com.sirius.model.bo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 拼团活动统计业务对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TeamStatisticBO {
    private Integer allTeamCount;
    private Integer allTeamCompleteCount;
    // 本节口径是锁单名额总量，不是去重用户数。
    private Integer allTeamUserCount;
}
