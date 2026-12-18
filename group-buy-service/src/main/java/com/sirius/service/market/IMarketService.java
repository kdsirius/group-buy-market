package com.sirius.service.market;

import com.sirius.model.bo.TrialBalanceBO;
import com.sirius.model.bo.UserGroupBuyOrderDetailBO;
import com.sirius.model.bo.TeamStatisticBO;

import java.util.List;

public interface IMarketService {

    List<UserGroupBuyOrderDetailBO> queryInProgressUserGroupBuyOrderDetailList(
            Long activityId, String userId, Integer ownerCount, Integer randomCount);

    TeamStatisticBO queryTeamStatisticByActivityId(Long activityId);

    TrialBalanceBO indexMarketTrial(com.sirius.model.dto.request.MarketProductRequest request) throws Exception;
}
