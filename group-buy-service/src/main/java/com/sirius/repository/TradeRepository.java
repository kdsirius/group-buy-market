package com.sirius.repository;

import com.alibaba.fastjson.JSON;
import com.sirius.client.redis.IRedisService;
import com.sirius.common.Constants;
import com.sirius.common.enums.ActivityStatus;
import com.sirius.common.enums.GroupBuyOrderStatus;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import com.sirius.config.dcc.DCCService;
import com.sirius.mapper.IGroupBuyActivityDao;
import com.sirius.mapper.IGroupBuyOrderDao;
import com.sirius.mapper.IGroupBuyOrderListDao;
import com.sirius.mapper.INotifyTaskDao;
import com.sirius.model.PayActivity;
import com.sirius.model.PayDiscount;
import com.sirius.model.bo.*;
import com.sirius.model.dto.request.SettlementMarketPayOrderRequestDTO;
import com.sirius.model.enums.NotifyType;
import com.sirius.model.enums.RefundType;
import com.sirius.model.enums.TaskNotifyCategory;
import com.sirius.model.enums.TradeOrderStatus;
import com.sirius.model.po.GroupBuyActivity;
import com.sirius.model.po.GroupBuyOrder;
import com.sirius.model.po.GroupBuyOrderList;
import com.sirius.model.po.NotifyTask;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 交易仓储服务。
 */
@Slf4j
@Repository
public class TradeRepository {

    @Resource
    private IGroupBuyOrderDao groupBuyOrderDao;

    @Resource
    private IGroupBuyOrderListDao groupBuyOrderListDao;

    @Resource
    private IGroupBuyActivityDao groupBuyActivityDao;

    @Resource
    private INotifyTaskDao notifyTaskDao;

    @Resource
    private DCCService dccService;

    @Resource
    private IRedisService redisService;

    @Value("${spring.rabbitmq.config.producer.topic_team_success.routing_key}")
    private String topicTeamSuccess;

    @Value("${spring.rabbitmq.config.producer.topic_team_refund.routing_key}")
    private String topicTeamRefund;

    public List<NotifyTaskBO> queryUnExecutedNotifyTaskList() {
        return toNotifyTasks(notifyTaskDao.queryUnExecutedNotifyTaskList());
    }

    public List<NotifyTaskBO> queryUnExecutedNotifyTaskList(String teamId) {
        return toNotifyTasks(notifyTaskDao.queryUnExecutedNotifyTaskByTeamId(teamId));
    }

    // 两个查询共用映射，避免同一字段在两处漏传。
    private List<NotifyTaskBO> toNotifyTasks(List<NotifyTask> tasks) {
        if (tasks == null || tasks.isEmpty()) {
            return Collections.emptyList();
        }
        return tasks.stream()
                .map(task -> NotifyTaskBO.builder()
                        .teamId(task.getTeamId())
                        .notifyCategory(task.getNotifyCategory())
                        .notifyType(task.getNotifyType())
                        .notifyMQ(task.getNotifyMQ())
                        .notifyUrl(task.getNotifyUrl())
                        .notifyCount(task.getNotifyCount())
                        .parameterJson(task.getParameterJson())
                        .uuid(task.getUuid())
                        .build())
                .collect(Collectors.toList());
    }

    public int updateNotifyTaskStatusSuccess(NotifyTaskBO notifyTask) {
        return notifyTaskDao.updateNotifyTaskStatusSuccess(toNotifyTaskKey(notifyTask));
    }

    public int updateNotifyTaskStatusRetry(NotifyTaskBO notifyTask) {
        return notifyTaskDao.updateNotifyTaskStatusRetry(toNotifyTaskKey(notifyTask));
    }

    public int updateNotifyTaskStatusError(NotifyTaskBO notifyTask) {
        return notifyTaskDao.updateNotifyTaskStatusError(toNotifyTaskKey(notifyTask));
    }

    private NotifyTask toNotifyTaskKey(NotifyTaskBO notifyTask) {
        return NotifyTask.builder()
                .teamId(notifyTask.getTeamId())
                .uuid(notifyTask.getUuid())
                .build();
    }

    public boolean isSCBlackIntercept(String source, String channel) {
        return dccService.isSCBlackIntercept(source, channel);
    }

    public MarketPayOrderBO queryMarketPayOrderByOutTradeNo(String userId, String outTradeNo) {
        GroupBuyOrderList req = new GroupBuyOrderList();
        req.setUserId(userId);
        req.setOutTradeNo(outTradeNo);
        GroupBuyOrderList record = groupBuyOrderListDao.queryGroupBuyOrderRecordByOutTradeNo(req);
        if (null == record) return null;
        return MarketPayOrderBO.builder()
                .teamId(record.getTeamId())
                .orderId(record.getOrderId())
                .originalPrice(record.getOriginalPrice())
                .deductionPrice(record.getDeductionPrice())
                .payPrice(record.getPayPrice())
                .tradeOrderStatus(TradeOrderStatus.valueOf(record.getStatus()))
                .build();
    }

    @Transactional(timeout = 500)
    public MarketPayOrderBO lockMarketPayOrder(String userId, PayActivity payActivity,
                                               PayDiscount payDiscount, Integer userTakeOrderCount) {
        NotifyConfigBO notifyConfig = payDiscount.getNotifyConfig();

        // 判断是否有团 - teamId为空 -> 新团、teamId不为空 -> 老团
        String teamId = payActivity.getTeamId();
        if (StringUtils.isBlank(teamId)) {
            // 替代公司使用的雪花ID
            teamId = RandomStringUtils.randomNumeric(8);

            Date validStartTime = new Date();
            Calendar calendar = Calendar.getInstance();
            calendar.setTime(validStartTime);
            calendar.add(Calendar.MINUTE, payActivity.getValidTime());
            Date validEndTime = calendar.getTime();

            // 构建拼团订单
            GroupBuyOrder groupBuyOrder = GroupBuyOrder.builder()
                    .teamId(teamId)
                    .activityId(payActivity.getActivityId())
                    .source(payDiscount.getSource())
                    .channel(payDiscount.getChannel())
                    .originalPrice(payDiscount.getOriginalPrice())
                    .deductionPrice(payDiscount.getDeductionPrice())
                    .payPrice(payDiscount.getPayPrice())
                    .targetCount(payActivity.getTargetCount())
                    .completeCount(0)
                    .lockCount(1)
                    .validStartTime(validStartTime)
                    .validEndTime(validEndTime)
                    .notifyType(notifyConfig.getNotifyType().getCode())
                    .notifyUrl(notifyConfig.getNotifyUrl())
                    .build();

            // 写入记录
            groupBuyOrderDao.insert(groupBuyOrder);
        } else {
            // 如果不等于1则表示拼团已满，抛出异常
            int updateAddTargetCount = groupBuyOrderDao.updateAddLockCount(teamId);
            if (1 != updateAddTargetCount) {
                throw new AppException(ResponseCode.E0005);
            }
        }
        String orderId = RandomStringUtils.randomNumeric(12);
        GroupBuyOrderList groupBuyOrderList = GroupBuyOrderList.builder()
                .userId(userId)
                .teamId(teamId)
                .orderId(orderId)
                .activityId(payActivity.getActivityId())
                .startTime(payActivity.getStartTime())
                .endTime(payActivity.getEndTime())
                .goodsId(payDiscount.getGoodsId())
                .source(payDiscount.getSource())
                .channel(payDiscount.getChannel())
                .originalPrice(payDiscount.getOriginalPrice())
                .deductionPrice(payDiscount.getDeductionPrice())
                .payPrice(payDiscount.getPayPrice())
                .status(TradeOrderStatus.CREATE.getCode())
                .outTradeNo(payDiscount.getOutTradeNo())
                // 构建 bizId 唯一值；活动id_用户id_参与次数增加
                .bizId(payActivity.getActivityId() + Constants.UNDERLINE + userId + Constants.UNDERLINE + (userTakeOrderCount + 1))
                .build();

        try {
            // 写入拼团记录
            groupBuyOrderListDao.insert(groupBuyOrderList);
        } catch (Exception e) {
            throw new AppException(ResponseCode.INDEX_EXCEPTION);
        }

        return MarketPayOrderBO.builder()
                .teamId(teamId)
                .orderId(orderId)
                .originalPrice(payDiscount.getOriginalPrice())
                .deductionPrice(payDiscount.getDeductionPrice())
                .payPrice(payDiscount.getPayPrice())
                .tradeOrderStatus(TradeOrderStatus.CREATE)
                .build();
    }

    public GroupBuyProgressBO queryGroupBuyProgress(String teamId) {
        GroupBuyOrder groupBuyOrder = groupBuyOrderDao.queryGroupBuyProgress(teamId);
        if (null == groupBuyOrder) return null;
        return GroupBuyProgressBO.builder()
                .targetCount(groupBuyOrder.getTargetCount())
                .completeCount(groupBuyOrder.getCompleteCount())
                .lockCount(groupBuyOrder.getLockCount())
                .build();
    }

    public GroupBuyActivityBO queryGroupBuyActivityByActivityId(Long activityId) {
        GroupBuyActivity groupBuyActivity = groupBuyActivityDao.queryGroupBuyActivityByActivityId(activityId);
        if (null == groupBuyActivity) return null;
        return GroupBuyActivityBO.builder()
                .activityId(groupBuyActivity.getActivityId())
                .activityName(groupBuyActivity.getActivityName())
                .discountId(groupBuyActivity.getDiscountId())
                .groupType(groupBuyActivity.getGroupType())
                .takeLimitCount(groupBuyActivity.getTakeLimitCount())
                .target(groupBuyActivity.getTarget())
                .validTime(groupBuyActivity.getValidTime())
                .status(ActivityStatus.valueOf(groupBuyActivity.getStatus()))
                .startTime(groupBuyActivity.getStartTime())
                .endTime(groupBuyActivity.getEndTime())
                .tagId(groupBuyActivity.getTagId())
                .tagScope(groupBuyActivity.getTagScope())
                .build();
    }

    public Integer queryOrderCountByActivityId(Long activityId, String userId) {
        GroupBuyOrderList groupBuyOrderListReq = GroupBuyOrderList.builder()
                .activityId(activityId)
                .userId(userId)
                .build();
        return groupBuyOrderListDao.queryOrderCountByActivityId(groupBuyOrderListReq);
    }

    public GroupBuyTeamBO queryGroupBuyTeamByTeamId(String teamId) {
        GroupBuyOrder groupBuyOrder = groupBuyOrderDao.queryGroupBuyTeamByTeamId(teamId);
        if (null == groupBuyOrder) {
            return null;
        }
        return GroupBuyTeamBO.builder()
                .teamId(groupBuyOrder.getTeamId())
                .activityId(groupBuyOrder.getActivityId())
                .targetCount(groupBuyOrder.getTargetCount())
                .completeCount(groupBuyOrder.getCompleteCount())
                .lockCount(groupBuyOrder.getLockCount())
                .status(GroupBuyOrderStatus.valueOf(groupBuyOrder.getStatus()))
                .validStartTime(groupBuyOrder.getValidStartTime())
                .validEndTime(groupBuyOrder.getValidEndTime())
                .notifyConfig(NotifyConfigBO.builder()
                        .notifyType(NotifyType.valueOf(groupBuyOrder.getNotifyType()))
                        .notifyMQ(topicTeamSuccess)
                        .notifyUrl(groupBuyOrder.getNotifyUrl())
                        .build())
                .build();
    }

    @Transactional(timeout = 500)
    public boolean settlementMarketPayOrder(String userId, GroupBuyTeamBO groupBuyTeam,
                                            SettlementMarketPayOrderRequestDTO request) {
        NotifyConfigBO notifyConfig = groupBuyTeam.getNotifyConfig();
        // 1. 更新拼团订单明细状态
        GroupBuyOrderList groupBuyOrderListReq = new GroupBuyOrderList();
        groupBuyOrderListReq.setUserId(userId);
        groupBuyOrderListReq.setOutTradeNo(request.getOutTradeNo());
        groupBuyOrderListReq.setOutTradeTime(request.getOutTradeTime());
        int updateOrderListStatusCount = groupBuyOrderListDao.updateOrderListStatus2COMPLETE(groupBuyOrderListReq);
        if (1 != updateOrderListStatusCount) {
            throw new AppException(ResponseCode.UPDATE_ZERO);
        }
        // 2. 更新拼团达成数量
        int updateAddCount = groupBuyOrderDao.updateAddCompleteCount(groupBuyTeam.getTeamId());
        if (1 != updateAddCount) {
            throw new AppException(ResponseCode.UPDATE_ZERO);
        }
        // 3. 更新拼团完成状态
        if (groupBuyTeam.getTargetCount() - groupBuyTeam.getCompleteCount() == 1) {
            int updateOrderStatusCount = groupBuyOrderDao.updateOrderStatus2COMPLETE(groupBuyTeam.getTeamId());
            if (1 != updateOrderStatusCount) {
                throw new AppException(ResponseCode.UPDATE_ZERO);
            }

            // 查询拼团交易完成外部单号列表
            List<String> outTradeNoList = groupBuyOrderListDao.queryGroupBuyCompleteOrderOutTradeNoListByTeamId(groupBuyTeam.getTeamId());

            // 拼团完成写入回调任务记录
            NotifyTask notifyTask = new NotifyTask();
            notifyTask.setActivityId(groupBuyTeam.getActivityId());
            notifyTask.setTeamId(groupBuyTeam.getTeamId());
            notifyTask.setNotifyCategory(TaskNotifyCategory.TRADE_SETTLEMENT.getCode());
            notifyTask.setNotifyType(notifyConfig.getNotifyType().getCode());
            notifyTask.setNotifyMQ(NotifyType.MQ.equals(notifyConfig.getNotifyType())
                    ? notifyConfig.getNotifyMQ() : null);
            notifyTask.setNotifyUrl(NotifyType.HTTP.equals(notifyConfig.getNotifyType())
                    ? notifyConfig.getNotifyUrl() : null);
            notifyTask.setNotifyCount(0);
            notifyTask.setNotifyStatus(0);
            notifyTask.setUuid(groupBuyTeam.getTeamId() + Constants.UNDERLINE
                    + TaskNotifyCategory.TRADE_SETTLEMENT.getCode() + Constants.UNDERLINE
                    + request.getOutTradeNo());
            notifyTask.setParameterJson(JSON.toJSONString(new HashMap<String, Object>() {{
                put("teamId", groupBuyTeam.getTeamId());
                put("outTradeNoList", outTradeNoList);
            }}));
            notifyTaskDao.insert(notifyTask);
            return true;
        }
        return false;
    }

    /**
     * 未支付未成团退单：同一本地事务内将订单明细置为已退单（CAS 校验 status=0）、
     * 扣减拼团锁单量（校验 status=0 且不减为负），并写入退单 MQ 通知任务。
     * 任一更新影响行数不为 1 均抛出 UPDATE_ZERO 触发事务回滚。
     */
    @Transactional(timeout = 500)
    public NotifyTaskBO unpaid2Refund(TradeRefundOrderBO refundOrder, int lockCountDelta) {
        // 保留 userId 作为分库分表路由键，配合 orderId + status=0 做旧状态 CAS
        GroupBuyOrderList orderListReq = new GroupBuyOrderList();
        orderListReq.setUserId(refundOrder.getUserId());
        orderListReq.setOrderId(refundOrder.getOrderId());

        int updateOrderListCount = groupBuyOrderListDao.unpaid2Refund(orderListReq);
        if (1 != updateOrderListCount) {
            log.error("逆向流程，更新订单状态(退单)失败 userId:{} orderId:{}",
                    refundOrder.getUserId(), refundOrder.getOrderId());
            throw new AppException(ResponseCode.UPDATE_ZERO);
        }

        GroupBuyOrder orderReq = new GroupBuyOrder();
        orderReq.setTeamId(refundOrder.getTeamId());
        orderReq.setLockCount(lockCountDelta);

        int updateTeamCount = groupBuyOrderDao.unpaid2Refund(orderReq);
        if (1 != updateTeamCount) {
            log.error("逆向流程-unpaid2Refund，更新组队锁单量(退单)失败 userId:{} teamId:{} orderId:{}",
                    refundOrder.getUserId(), refundOrder.getTeamId(), refundOrder.getOrderId());
            throw new AppException(ResponseCode.UPDATE_ZERO);
        }

        return insertRefundNotifyTask(refundOrder, TaskNotifyCategory.TRADE_UNPAID2REFUND, RefundType.UNPAID_UNLOCK);
    }

    /**
     * 已支付未成团退单：同一本地事务内将订单明细置为已退单（CAS 校验 status=1），
     * 扣减拼团锁单量与完成量（校验 status=0 且两计数均不减为负），并写入退单 MQ 通知任务。
     * 任一更新影响行数不为 1 均抛出 UPDATE_ZERO 触发整事务回滚。
     */
    @Transactional(timeout = 500)
    public NotifyTaskBO paid2Refund(TradeRefundOrderBO refundOrder, int lockCountDelta, int completeCountDelta) {
        // 保留 userId 作为分库分表路由键，配合 orderId + status=1 做旧状态 CAS
        GroupBuyOrderList orderListReq = new GroupBuyOrderList();
        orderListReq.setUserId(refundOrder.getUserId());
        orderListReq.setOrderId(refundOrder.getOrderId());

        int updateOrderListCount = groupBuyOrderListDao.paid2Refund(orderListReq);
        if (1 != updateOrderListCount) {
            log.error("逆向流程-paid2Refund，更新订单状态(退单)失败 userId:{} orderId:{}",
                    refundOrder.getUserId(), refundOrder.getOrderId());
            throw new AppException(ResponseCode.UPDATE_ZERO);
        }

        GroupBuyOrder orderReq = new GroupBuyOrder();
        orderReq.setTeamId(refundOrder.getTeamId());
        orderReq.setLockCount(lockCountDelta);
        orderReq.setCompleteCount(completeCountDelta);

        int updateTeamCount = groupBuyOrderDao.paid2Refund(orderReq);
        if (1 != updateTeamCount) {
            log.error("逆向流程-paid2Refund，更新组队记录(退单)失败 userId:{} teamId:{} orderId:{}",
                    refundOrder.getUserId(), refundOrder.getTeamId(), refundOrder.getOrderId());
            throw new AppException(ResponseCode.UPDATE_ZERO);
        }

        return insertRefundNotifyTask(refundOrder, TaskNotifyCategory.TRADE_PAID2REFUND, RefundType.PAID_UNFORMED);
    }

    /**
     * 已支付已成团退单：同一本地事务内将订单明细置为已退单（CAS 校验 status=1），
     * 按目标团状态分流更新团表（非末笔置 COMPLETE_FAIL(3)、末笔置 fail(2)，并带状态/计数守卫），
     * 同事务写入退单 MQ 通知任务。任一更新影响行数不为 1 均抛出 UPDATE_ZERO 触发整事务回滚。
     */
    @Transactional(timeout = 500)
    public NotifyTaskBO paidTeam2Refund(TradeRefundOrderBO refundOrder,
                                        int lockCountDelta,
                                        int completeCountDelta,
                                        GroupBuyOrderStatus targetTeamStatus) {
        if (!GroupBuyOrderStatus.COMPLETE_FAIL.equals(targetTeamStatus)
                && !GroupBuyOrderStatus.fail.equals(targetTeamStatus)) {
            log.error("逆向流程-paidTeam2Refund，非法的目标团状态 userId:{} teamId:{} targetTeamStatus:{}",
                    refundOrder.getUserId(), refundOrder.getTeamId(), targetTeamStatus);
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER);
        }

        GroupBuyOrderList orderListReq = new GroupBuyOrderList();
        orderListReq.setUserId(refundOrder.getUserId());
        orderListReq.setOrderId(refundOrder.getOrderId());

        int updateOrderListCount = groupBuyOrderListDao.paidTeam2Refund(orderListReq);
        if (1 != updateOrderListCount) {
            log.error("逆向流程-paidTeam2Refund，更新订单状态(退单)失败 userId:{} orderId:{}",
                    refundOrder.getUserId(), refundOrder.getOrderId());
            throw new AppException(ResponseCode.UPDATE_ZERO);
        }

        GroupBuyOrder orderReq = new GroupBuyOrder();
        orderReq.setTeamId(refundOrder.getTeamId());
        orderReq.setLockCount(lockCountDelta);
        orderReq.setCompleteCount(completeCountDelta);

        if (GroupBuyOrderStatus.COMPLETE_FAIL.equals(targetTeamStatus)) {
            int updateTeamCount = groupBuyOrderDao.paidTeam2Refund(orderReq);
            if (1 != updateTeamCount) {
                log.error("逆向流程-paidTeam2Refund，更新组队记录(完成-含退单)失败 userId:{} teamId:{} orderId:{}",
                        refundOrder.getUserId(), refundOrder.getTeamId(), refundOrder.getOrderId());
                throw new AppException(ResponseCode.UPDATE_ZERO);
            }
        } else {
            int updateTeamFailCount = groupBuyOrderDao.paidTeam2RefundFail(orderReq);
            if (1 != updateTeamFailCount) {
                log.error("逆向流程-paidTeam2RefundFail，更新组队记录(失败)失败 userId:{} teamId:{} orderId:{}",
                        refundOrder.getUserId(), refundOrder.getTeamId(), refundOrder.getOrderId());
                throw new AppException(ResponseCode.UPDATE_ZERO);
            }
        }

        return insertRefundNotifyTask(refundOrder, TaskNotifyCategory.TRADE_PAID_TEAM2REFUND, RefundType.PAID_FORMED);
    }

    private NotifyTaskBO insertRefundNotifyTask(TradeRefundOrderBO refundOrder,
                                                TaskNotifyCategory category,
                                                RefundType refundType) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", refundType.getCode());
        payload.put("userId", refundOrder.getUserId());
        payload.put("teamId", refundOrder.getTeamId());
        payload.put("orderId", refundOrder.getOrderId());
        payload.put("outTradeNo", refundOrder.getOutTradeNo());
        payload.put("activityId", refundOrder.getActivityId());

        String uuid = refundOrder.getTeamId() + Constants.UNDERLINE
                + category.getCode() + Constants.UNDERLINE
                + refundOrder.getOrderId();

        NotifyTask notifyTask = new NotifyTask();
        notifyTask.setActivityId(refundOrder.getActivityId());
        notifyTask.setTeamId(refundOrder.getTeamId());
        notifyTask.setNotifyCategory(category.getCode());
        notifyTask.setNotifyType(NotifyType.MQ.getCode());
        notifyTask.setNotifyMQ(topicTeamRefund);
        notifyTask.setNotifyCount(0);
        notifyTask.setNotifyStatus(0);
        notifyTask.setUuid(uuid);
        notifyTask.setParameterJson(JSON.toJSONString(payload));

        notifyTaskDao.insert(notifyTask);

        return NotifyTaskBO.builder()
                .teamId(notifyTask.getTeamId())
                .notifyCategory(notifyTask.getNotifyCategory())
                .notifyType(notifyTask.getNotifyType())
                .notifyMQ(notifyTask.getNotifyMQ())
                .notifyCount(notifyTask.getNotifyCount())
                .parameterJson(notifyTask.getParameterJson())
                .uuid(notifyTask.getUuid())
                .build();
    }

    /**
     * 组队库存原子预占 Lua 脚本：
     * KEYS[1] = 参团计数 key（不含开团首笔，满团时最大值为 target - 1 + recovery）
     * KEYS[2] = 失败恢复量 key
     * ARGV[1] = target（团总目标人数，含开团首笔）
     * ARGV[2] = ttlSeconds（过期秒数）
     * <p>
     * 原子完成“读取恢复量 → 校验是否越界 → 未越界才自增并续期”，避免超限请求污染计数或非原子回写导致的死锁与倒退。
     * 返回值：>0 表示本次抢到的团内逻辑序号（从 2 开始）；-1 表示名额不足。
     */
    private static final String OCCUPY_TEAM_STOCK_LUA =
            "local current = tonumber(redis.call('GET', KEYS[1])) or 0; " +
            "local recovery = tonumber(redis.call('GET', KEYS[2])) or 0; " +
            "local target = tonumber(ARGV[1]); " +
            "local ttl = tonumber(ARGV[2]); " +
            "if (current + 2) > (target + recovery) then " +
            "  return -1; " +
            "end; " +
            "local nextStock = redis.call('INCR', KEYS[1]); " +
            "if ttl and ttl > 0 then " +
            "  redis.call('EXPIRE', KEYS[1], ttl); " +
            "end; " +
            "return nextStock + 1;";

    /**
     * 为已存在的拼团原子预占一个参团名额。
     *
     * @return true 表示 Redis 预占成功，false 表示名额不足或序号兜底 key 冲突
     */
    public boolean occupyTeamStock(Long activityId, String teamId, Integer target, Integer validTime) {
        if (StringUtils.isBlank(teamId)) {
            // 首次开团由数据库创建首笔 lock_count，不需要预占参团库存。
            return true;
        }
        if (target == null || target <= 1) {
            return false;
        }

        String teamStockKey = generateTeamStockKey(activityId, teamId);
        String recoveryTeamStockKey = generateRecoveryTeamStockKey(activityId, teamId);
        long ttlMinutes = resolveStockTtlMinutes(validTime);
        long ttlSeconds = TimeUnit.MINUTES.toSeconds(ttlMinutes);

        // 通过 Lua 原子判断上限并自增，超限时直接返回 -1，绝不污染计数 key。
        Long occupy = redisService.evalLong(
                OCCUPY_TEAM_STOCK_LUA,
                Arrays.asList(teamStockKey, recoveryTeamStockKey),
                target,
                ttlSeconds);
        if (occupy == null || occupy <= 0) {
            return false;
        }

        // Lua 递增通常已经能产生唯一序号，SET NX 作为异常场景下重复序号的兜底校验。
        String occupyKey = teamStockKey + Constants.UNDERLINE + occupy;
        Boolean locked = redisService.setNx(occupyKey, ttlMinutes, TimeUnit.MINUTES);
        if (!Boolean.TRUE.equals(locked)) {
            log.warn("组队库存序号占位失败 key:{}", occupyKey);
        }
        return Boolean.TRUE.equals(locked);
    }

    /**
     * 数据库锁单失败后记录一次 Redis 预占恢复量，并刷新过期时间。
     */
    public void recoveryTeamStock(Long activityId, String teamId, Integer validTime) {
        if (StringUtils.isBlank(teamId)) {
            return;
        }
        long ttlMinutes = resolveStockTtlMinutes(validTime);
        redisService.incr(generateRecoveryTeamStockKey(activityId, teamId), ttlMinutes, TimeUnit.MINUTES);
    }

    /**
     * 退单 MQ 消费幂等恢复 Redis 锁单量：
     * 1. 通过订单级防重锁（30 天 TTL）保证同一笔退单最多只递增一次 _recovery；
     * 2. 使用带 1 天 TTL 的原子自增脚本递增 _recovery，防止新建孤儿 Key 永久残留；
     * 3. 递增异常时释放防重锁并重抛原始异常，交由 RabbitMQ 重试保障最终一致。
     */
    public void refund2AddRecovery(String recoveryTeamStockKey, String orderId) {
        if (StringUtils.isBlank(recoveryTeamStockKey) || StringUtils.isBlank(orderId)) {
            log.warn("退单恢复锁单量参数不完整，跳过处理 recoveryTeamStockKey:{} orderId:{}",
                    recoveryTeamStockKey, orderId);
            return;
        }

        String lockKey = generateRefundLockKey(orderId);
        // 显式使用 TimeUnit.DAYS，避免将毫秒数误传为分钟导致超长 TTL
        Boolean lockAcquired = redisService.setNx(lockKey, 30L, TimeUnit.DAYS);
        if (!Boolean.TRUE.equals(lockAcquired)) {
            log.warn("订单 {} 恢复锁单量已执行或正在进行中，跳过重复消费 lockKey:{}", orderId, lockKey);
            return;
        }

        try {
            redisService.incr(recoveryTeamStockKey, 1L, TimeUnit.DAYS);
            log.info("订单 {} 恢复锁单量成功 recoveryTeamStockKey:{}", orderId, recoveryTeamStockKey);
        } catch (Exception e) {
            log.error("订单 {} 恢复锁单量失败，释放防重锁待 MQ 重试 recoveryTeamStockKey:{}",
                    orderId, recoveryTeamStockKey, e);
            try {
                redisService.remove(lockKey);
            } catch (Exception unlockEx) {
                log.warn("订单 {} 释放防重锁失败 lockKey:{}", orderId, lockKey, unlockEx);
            }
            throw e;
        }
    }

    private long resolveStockTtlMinutes(Integer validTime) {
        long baseMinutes = (validTime != null && validTime > 0) ? validTime : 0L;
        return baseMinutes + 60L;
    }

    public static String generateTeamStockKey(Long activityId, String teamId) {
        if (activityId == null || StringUtils.isBlank(teamId)) {
            return null;
        }
        return "group_buy_market_team_stock_"
                + activityId + Constants.UNDERLINE + teamId;
    }

    public static String generateRecoveryTeamStockKey(Long activityId, String teamId) {
        String teamStockKey = generateTeamStockKey(activityId, teamId);
        return teamStockKey == null ? null : teamStockKey + "_recovery";
    }

    /**
     * 查询超时未支付锁单列表并批量补齐所属拼团信息，供定时退单任务遍历处理。
     */
    public List<UserGroupBuyOrderDetailBO> queryTimeoutUnpaidOrderList() {
        List<GroupBuyOrderList> timeoutOrderLists = groupBuyOrderListDao.queryTimeoutUnpaidOrderList();
        if (timeoutOrderLists == null || timeoutOrderLists.isEmpty()) {
            return Collections.emptyList();
        }

        Set<String> teamIds = timeoutOrderLists.stream()
                .map(GroupBuyOrderList::getTeamId)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toSet());
        if (teamIds.isEmpty()) {
            return Collections.emptyList();
        }

        List<GroupBuyOrder> groupBuyOrders = groupBuyOrderDao.queryGroupBuyTeamByTeamIds(teamIds);
        if (groupBuyOrders == null || groupBuyOrders.isEmpty()) {
            return Collections.emptyList();
        }

        Map<String, GroupBuyOrder> teamMap = groupBuyOrders.stream()
                .collect(Collectors.toMap(GroupBuyOrder::getTeamId, order -> order, (first, second) -> first));

        List<UserGroupBuyOrderDetailBO> result = new ArrayList<>(timeoutOrderLists.size());
        for (GroupBuyOrderList orderList : timeoutOrderLists) {
            GroupBuyOrder team = teamMap.get(orderList.getTeamId());
            if (team == null) {
                log.warn("超时未支付订单对应拼团记录不存在，跳过处理 userId:{} teamId:{} outTradeNo:{}",
                        orderList.getUserId(), orderList.getTeamId(), orderList.getOutTradeNo());
                continue;
            }
            result.add(UserGroupBuyOrderDetailBO.builder()
                    .userId(orderList.getUserId())
                    .teamId(team.getTeamId())
                    .activityId(team.getActivityId())
                    .targetCount(team.getTargetCount())
                    .completeCount(team.getCompleteCount())
                    .lockCount(team.getLockCount())
                    .validStartTime(team.getValidStartTime())
                    .validEndTime(team.getValidEndTime())
                    .outTradeNo(orderList.getOutTradeNo())
                    .source(orderList.getSource())
                    .channel(orderList.getChannel())
                    .build());
        }
        return result;
    }

    public static String generateRefundLockKey(String orderId) {
        if (StringUtils.isBlank(orderId)) {
            return null;
        }
        return "group_buy_market_refund_lock_" + orderId;
    }
}
