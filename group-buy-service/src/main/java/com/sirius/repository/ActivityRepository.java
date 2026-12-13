package com.sirius.repository;

import com.sirius.client.redis.IRedisService;
import com.sirius.client.redis.RedisCacheHelper;
import com.sirius.config.dcc.DCCService;
import com.sirius.mapper.IGroupBuyActivityDao;
import com.sirius.mapper.IGroupBuyDiscountDao;
import com.sirius.mapper.IGroupBuyOrderDao;
import com.sirius.mapper.IGroupBuyOrderListDao;
import com.sirius.mapper.ISCSkuActivityDao;
import com.sirius.mapper.ISkuDao;
import com.sirius.model.bo.GroupBuyActivityDiscountBO;
import com.sirius.model.bo.SCSkuActivityBO;
import com.sirius.model.bo.SkuBO;
import com.sirius.model.bo.TeamStatisticBO;
import com.sirius.model.bo.UserGroupBuyOrderDetailBO;
import com.sirius.model.enums.DiscountTypeEnum;
import com.sirius.model.po.GroupBuyActivity;
import com.sirius.model.po.GroupBuyDiscount;
import com.sirius.model.po.GroupBuyOrder;
import com.sirius.model.po.GroupBuyOrderList;
import com.sirius.model.po.SCSkuActivity;
import com.sirius.model.po.Sku;
import org.redisson.api.RBitSet;
import org.springframework.stereotype.Repository;

import javax.annotation.Resource;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 活动仓储服务。
 */
@Repository
public class ActivityRepository {
    @Resource
    private IGroupBuyActivityDao groupBuyActivityDao;

    @Resource
    private IGroupBuyDiscountDao groupBuyDiscountDao;

    @Resource
    private ISkuDao skuDao;

    @Resource
    private ISCSkuActivityDao scSkuActivityDao;

    /**
     * 活动与折扣配置缓存默认 TTL（分钟），兜底防止配置变更后缓存永久脏读。
     */
    private static final long ACTIVITY_DISCOUNT_CACHE_TTL_MINUTES = 30L;

    @Resource
    private IRedisService redisService;

    @Resource
    private RedisCacheHelper redisCacheHelper;

    @Resource
    private DCCService dccService;

    @Resource
    private IGroupBuyOrderListDao groupBuyOrderListDao;

    @Resource
    IGroupBuyOrderDao groupBuyOrderDao;

    public List<UserGroupBuyOrderDetailBO> queryInProgressUserGroupBuyOrderDetailListByOwner(Long activityId,
                                                                                             String userId, Integer ownerCount) {
        GroupBuyOrderList request = new GroupBuyOrderList();
        request.setActivityId(activityId);
        request.setUserId(userId);
        request.setCount(ownerCount);
        return assembleTeams(groupBuyOrderListDao.queryInProgressUserGroupBuyOrderDetailListByUserId(request));
    }

    public List<UserGroupBuyOrderDetailBO> queryInProgressUserGroupBuyOrderDetailListByRandom(Long activityId, String userId, Integer randomCount) {
        GroupBuyOrderList request = new GroupBuyOrderList();
        request.setActivityId(activityId);
        request.setUserId(userId);
        // 展示最多2条时，先查询4条候选，再打乱抽取。
        request.setCount(randomCount * 2);
        // DAO返回的候选复制后再打乱，避免修改调用方提供的列表。
        List<GroupBuyOrderList> rows = new ArrayList<>(
                groupBuyOrderListDao.queryInProgressUserGroupBuyOrderDetailListByRandom(request));
        Collections.shuffle(rows);
        if (rows.size() > randomCount) rows = rows.subList(0, randomCount);
        return assembleTeams(rows);
    }

    private List<UserGroupBuyOrderDetailBO> assembleTeams(List<GroupBuyOrderList> rows) {
        // 无候选就结束，否则批量SQL会出现IN ()。MyBatis的列表查询无结果返回空List。
        if (rows.isEmpty()) return Collections.emptyList();
        Set<String> ids = rows.stream().map(GroupBuyOrderList::getTeamId).collect(Collectors.toSet());
        Map<String, GroupBuyOrder> teams = groupBuyOrderDao.queryGroupBuyProgressByTeamIds(ids)
                .stream().collect(Collectors.toMap(GroupBuyOrder::getTeamId, team -> team));
        List<UserGroupBuyOrderDetailBO> result = new ArrayList<>();
        for (GroupBuyOrderList row : rows) {
            GroupBuyOrder team = teams.get(row.getTeamId());
            // 两次查询间团可能已满或截止，以第二次查到的可展示团为准。
            if (team == null) continue;
            result.add(UserGroupBuyOrderDetailBO.builder()
                    .userId(row.getUserId()).teamId(team.getTeamId()).activityId(team.getActivityId())
                    // SQL 已查到完成量，这里必须继续传给业务对象，首页才能返回。
                    .targetCount(team.getTargetCount())
                    .completeCount(team.getCompleteCount())
                    .lockCount(team.getLockCount()).validStartTime(team.getValidStartTime())
                    .validEndTime(team.getValidEndTime()).outTradeNo(row.getOutTradeNo())
                    .build());
        }
        return result;
    }

    public TeamStatisticBO queryTeamStatisticByActivityId(Long activityId) {
        return TeamStatisticBO.builder()
                .allTeamCount(groupBuyOrderDao.queryAllTeamCount(activityId))
                .allTeamCompleteCount(groupBuyOrderDao.queryAllTeamCompleteCount(activityId))
                .allTeamUserCount(groupBuyOrderDao.queryAllUserCount(activityId))
                .build();
    }

    public boolean isTagCrowdRange(String tagId, String userId) {
        RBitSet bitSet = redisService.getBitSet(tagId);
        if (!bitSet.isExists()) return true;
        // 判断用户是否在人群中
        return bitSet.get(redisService.getIndexFromUserId(userId));
    }

    public SCSkuActivityBO querySCSkuActivityBySCGoodsId(String source, String channel, String goodsId) {
        SCSkuActivity scSkuActivityReq = new SCSkuActivity();
        scSkuActivityReq.setSource(source);
        scSkuActivityReq.setChannel(channel);
        scSkuActivityReq.setGoodsId(goodsId);

        SCSkuActivity scSkuActivityRes = scSkuActivityDao.querySCSkuActivityBySCGoodsId(scSkuActivityReq);
        if (scSkuActivityRes == null) return null;

        return SCSkuActivityBO.builder()
                .source(scSkuActivityRes.getSource())
                .chanel(scSkuActivityRes.getChannel())
                .activityId(scSkuActivityRes.getActivityId())
                .goodsId(scSkuActivityRes.getGoodsId())
                .build();
    }

    public GroupBuyActivityDiscountBO queryGroupBuyActivityDiscount(Long activityId) {
        // 首页试算只缓存生效活动（status=1）；若后续接入管理后台更新配置，需按 Cache-Aside 规范“先更库、再删缓存”。
        GroupBuyActivity groupBuyActivityRes = redisCacheHelper.getFromCacheOrDb(
                GroupBuyActivity.cacheRedisKey(activityId),
                () -> groupBuyActivityDao.queryValidGroupBuyActivityByActivityId(activityId),
                ACTIVITY_DISCOUNT_CACHE_TTL_MINUTES,
                TimeUnit.MINUTES);
        if (groupBuyActivityRes == null) return null;

        String discountId = groupBuyActivityRes.getDiscountId();
        GroupBuyDiscount groupBuyDiscountRes = redisCacheHelper.getFromCacheOrDb(
                GroupBuyDiscount.cacheRedisKey(discountId),
                () -> groupBuyDiscountDao.queryGroupBuyActivityDiscountByDiscountId(discountId),
                ACTIVITY_DISCOUNT_CACHE_TTL_MINUTES,
                TimeUnit.MINUTES);
        if (groupBuyDiscountRes == null) return null;

        GroupBuyActivityDiscountBO.GroupBuyDiscount groupBuyDiscount = GroupBuyActivityDiscountBO.GroupBuyDiscount.builder()
                .discountName(groupBuyDiscountRes.getDiscountName())
                .discountDesc(groupBuyDiscountRes.getDiscountDesc())
                .discountType(DiscountTypeEnum.get(groupBuyDiscountRes.getDiscountType()))
                .marketPlan(groupBuyDiscountRes.getMarketPlan())
                .marketExpr(groupBuyDiscountRes.getMarketExpr())
                .tagId(groupBuyDiscountRes.getTagId())
                .build();

        return GroupBuyActivityDiscountBO.builder()
                .activityId(groupBuyActivityRes.getActivityId())
                .activityName(groupBuyActivityRes.getActivityName())
                .groupBuyDiscount(groupBuyDiscount)
                .groupType(groupBuyActivityRes.getGroupType())
                .takeLimitCount(groupBuyActivityRes.getTakeLimitCount())
                .target(groupBuyActivityRes.getTarget())
                .validTime(groupBuyActivityRes.getValidTime())
                .status(groupBuyActivityRes.getStatus())
                .startTime(groupBuyActivityRes.getStartTime())
                .endTime(groupBuyActivityRes.getEndTime())
                .tagId(groupBuyActivityRes.getTagId())
                .tagScope(groupBuyActivityRes.getTagScope())
                .build();
    }

    public SkuBO querySkuByGoodsId(String goodsId) {
        Sku sku = skuDao.querySkuByGoodsId(goodsId);
        if (sku == null) return null;
        return SkuBO.builder()
                .goodsId(goodsId)
                .goodsName(sku.getGoodsName())
                .originalPrice(sku.getOriginalPrice())
                .build();
    }

    public boolean downgradeSwitch() {
        return dccService.isDowngradeSwitch();
    }

    public boolean cutRange(String userId) {
        return dccService.isCutRange(userId);
    }
}
