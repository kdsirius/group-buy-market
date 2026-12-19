package com.sirius.test.service.trade;

import com.alibaba.fastjson.JSON;
import com.sirius.client.redis.IRedisService;
import com.sirius.common.enums.ResponseCode;
import com.sirius.common.exception.AppException;
import com.sirius.mapper.IGroupBuyOrderDao;
import com.sirius.mapper.IGroupBuyOrderListDao;
import com.sirius.model.PayActivity;
import com.sirius.model.PayDiscount;
import com.sirius.model.bo.GroupBuyActivityBO;
import com.sirius.model.bo.GroupBuyActivityDiscountBO;
import com.sirius.model.bo.MarketPayOrderBO;
import com.sirius.model.bo.NotifyConfigBO;
import com.sirius.model.bo.TeamRefundSuccessBO;
import com.sirius.model.bo.TrialBalanceBO;
import com.sirius.model.dto.request.LockMarketPayOrderRequestDTO;
import com.sirius.model.dto.response.LockMarketPayOrderResponseDTO;
import com.sirius.model.enums.NotifyType;
import com.sirius.model.enums.RefundType;
import com.sirius.model.enums.TradeOrderStatus;
import com.sirius.mq.listener.RefundSuccessMessageListener;
import com.sirius.repository.TradeRepository;
import com.sirius.service.market.IMarketService;
import com.sirius.service.trade.ITradeTaskService;
import com.sirius.service.trade.impl.TradeRefundServiceImpl;
import com.sirius.service.trade.impl.TradeServiceImpl;
import com.sirius.service.trade.refund.IRefundOrderStrategy;
import com.sirius.service.trade.refund.impl.Paid2RefundStrategy;
import com.sirius.service.trade.refund.impl.PaidTeam2RefundStrategy;
import com.sirius.service.trade.refund.impl.Unpaid2RefundStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 43 / 2-29 消费退单 MQ 幂等恢复 Redis 锁单量纯内存回归单元测试（零外部依赖，随 CI 自动执行）。
 */
public class RefundReverseStockUnitTest {

    private IRedisService redisService;
    private IGroupBuyOrderDao groupBuyOrderDao;
    private IGroupBuyOrderListDao groupBuyOrderListDao;
    private TradeRepository realTradeRepository;
    private TradeRefundServiceImpl tradeRefundService;
    private RefundSuccessMessageListener listener;

    @BeforeEach
    public void setUp() {
        redisService = Mockito.mock(IRedisService.class);
        groupBuyOrderDao = Mockito.mock(IGroupBuyOrderDao.class);
        groupBuyOrderListDao = Mockito.mock(IGroupBuyOrderListDao.class);

        realTradeRepository = new TradeRepository();
        ReflectionTestUtils.setField(realTradeRepository, "redisService", redisService);
        ReflectionTestUtils.setField(realTradeRepository, "groupBuyOrderDao", groupBuyOrderDao);
        ReflectionTestUtils.setField(realTradeRepository, "groupBuyOrderListDao", groupBuyOrderListDao);

        Unpaid2RefundStrategy unpaidStrategy = new Unpaid2RefundStrategy();
        ReflectionTestUtils.setField(unpaidStrategy, "tradeRepository", realTradeRepository);

        Paid2RefundStrategy paidStrategy = new Paid2RefundStrategy();
        ReflectionTestUtils.setField(paidStrategy, "tradeRepository", realTradeRepository);

        PaidTeam2RefundStrategy paidTeamStrategy = new PaidTeam2RefundStrategy();
        ReflectionTestUtils.setField(paidTeamStrategy, "tradeRepository", realTradeRepository);

        Map<String, IRefundOrderStrategy> strategyMap = new HashMap<>();
        strategyMap.put("unpaid2RefundStrategy", unpaidStrategy);
        strategyMap.put("paid2RefundStrategy", paidStrategy);
        strategyMap.put("paidTeam2RefundStrategy", paidTeamStrategy);

        tradeRefundService = new TradeRefundServiceImpl(realTradeRepository, strategyMap);

        listener = new RefundSuccessMessageListener();
        ReflectionTestUtils.setField(listener, "tradeRefundService", tradeRefundService);
    }

    @Test
    public void test_refundTypeGetByCodeAndInvalidCodeProtection() {
        Assertions.assertEquals(RefundType.UNPAID_UNLOCK, RefundType.getByCode("unpaid_unlock"));
        Assertions.assertEquals(RefundType.PAID_UNFORMED, RefundType.getByCode("paid_unformed"));
        Assertions.assertEquals(RefundType.PAID_FORMED, RefundType.getByCode("paid_formed"));

        for (String invalid : new String[]{null, "", "  ", "unknown_refund_type"}) {
            try {
                RefundType.getByCode(invalid);
                Assertions.fail("非法退单编码应抛 E0107: " + invalid);
            } catch (AppException e) {
                Assertions.assertEquals(ResponseCode.E0107.getCode(), e.getCode());
            }
        }
    }

    @Test
    public void test_listenerConsumesUnpaidAndPaidUnformedAndIncrementsRecovery() {
        when(redisService.setNx(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(redisService.incr(anyString(), anyLong(), any(TimeUnit.class))).thenReturn(1L);

        String unpaidMsg = JSON.toJSONString(TeamRefundSuccessBO.builder()
                .type(RefundType.UNPAID_UNLOCK.getCode())
                .userId("xfg03")
                .teamId("29487599")
                .activityId(100123L)
                .orderId("069645854815")
                .build());
        listener.listener(unpaidMsg);

        String paidUnformedMsg = JSON.toJSONString(TeamRefundSuccessBO.builder()
                .type(RefundType.PAID_UNFORMED.getCode())
                .userId("xfg02")
                .teamId("29487599")
                .activityId(100123L)
                .orderId("630306594433")
                .build());
        listener.listener(paidUnformedMsg);

        String expectedRecoveryKey = "group_buy_market_team_stock_100123_29487599_recovery";
        Assertions.assertEquals(expectedRecoveryKey,
                TradeRepository.generateRecoveryTeamStockKey(100123L, "29487599"));
        Assertions.assertFalse(expectedRecoveryKey.contains("_key_"),
                "恢复库存 Key 必须与现态 Lua 脚本保持一致，禁止引入 _key_ 后缀导致失配");

        verify(redisService, times(1))
                .setNx("group_buy_market_refund_lock_069645854815", 30L, TimeUnit.DAYS);
        verify(redisService, times(1))
                .setNx("group_buy_market_refund_lock_630306594433", 30L, TimeUnit.DAYS);
        verify(redisService, times(2))
                .incr(expectedRecoveryKey, 1L, TimeUnit.DAYS);
        verify(redisService, never()).remove(anyString());
    }

    @Test
    public void test_paidFormedReverseStockSkipsRedisRecovery() {
        String paidFormedMsg = JSON.toJSONString(TeamRefundSuccessBO.builder()
                .type(RefundType.PAID_FORMED.getCode())
                .userId("xfg04")
                .teamId("15721600")
                .activityId(100123L)
                .orderId("663374201900")
                .build());

        listener.listener(paidFormedMsg);

        verifyNoInteractions(redisService);
    }

    @Test
    public void test_refund2AddRecoveryIdempotentSkipWhenLockAlreadyHeld() {
        String recoveryKey = TradeRepository.generateRecoveryTeamStockKey(100123L, "29487599");

        // 重复消费：setNx 返回 false
        when(redisService.setNx("group_buy_market_refund_lock_ord_dup", 30L, TimeUnit.DAYS))
                .thenReturn(Boolean.FALSE);
        realTradeRepository.refund2AddRecovery(recoveryKey, "ord_dup");

        // 异常防御：setNx 返回 null 时不能触发拆箱 NPE
        when(redisService.setNx("group_buy_market_refund_lock_ord_null", 30L, TimeUnit.DAYS))
                .thenReturn(null);
        realTradeRepository.refund2AddRecovery(recoveryKey, "ord_null");

        verify(redisService, never()).incr(anyString());
        verify(redisService, never()).incr(anyString(), anyLong(), any(TimeUnit.class));
        verify(redisService, never()).remove(anyString());
    }

    @Test
    public void test_refund2AddRecoveryReleasesLockAndRethrowsOnIncrFailure() {
        String recoveryKey = TradeRepository.generateRecoveryTeamStockKey(100123L, "29487599");
        String lockKey = "group_buy_market_refund_lock_ord_err_1";

        when(redisService.setNx(lockKey, 30L, TimeUnit.DAYS)).thenReturn(Boolean.TRUE);
        when(redisService.incr(recoveryKey, 1L, TimeUnit.DAYS))
                .thenThrow(new IllegalStateException("Redis incr timeout"));

        IllegalStateException ex = Assertions.assertThrows(IllegalStateException.class,
                () -> realTradeRepository.refund2AddRecovery(recoveryKey, "ord_err_1"));
        Assertions.assertEquals("Redis incr timeout", ex.getMessage());
        verify(redisService, times(1)).remove(lockKey);

        // 解锁二次异常不得掩盖原始异常
        String lockKey2 = "group_buy_market_refund_lock_ord_err_2";
        when(redisService.setNx(lockKey2, 30L, TimeUnit.DAYS)).thenReturn(Boolean.TRUE);
        doThrow(new RuntimeException("Redis unlock failed")).when(redisService).remove(lockKey2);

        IllegalStateException ex2 = Assertions.assertThrows(IllegalStateException.class,
                () -> realTradeRepository.refund2AddRecovery(recoveryKey, "ord_err_2"));
        Assertions.assertEquals("Redis incr timeout", ex2.getMessage());
        verify(redisService, times(1)).remove(lockKey2);
    }

    @Test
    public void test_refund2AddRecoveryBlankParameterGuard() {
        realTradeRepository.refund2AddRecovery(null, "ord_1");
        realTradeRepository.refund2AddRecovery("  ", "ord_1");
        realTradeRepository.refund2AddRecovery("group_buy_market_team_stock_100123_t1_recovery", null);
        realTradeRepository.refund2AddRecovery("group_buy_market_team_stock_100123_t1_recovery", " ");

        // activityId 或 teamId 缺失时 generateRecoveryTeamStockKey 返回 null，策略安全跳过不污染 Redis
        listener.listener(JSON.toJSONString(TeamRefundSuccessBO.builder()
                .type(RefundType.UNPAID_UNLOCK.getCode())
                .userId("xfg01")
                .activityId(null)
                .teamId("t1")
                .orderId("ord_missing_act")
                .build()));

        verifyNoInteractions(redisService);
    }

    @Test
    public void test_listenerRetryAndMalformedMessageHandling() {
        // 不可重试的毒消息：空串、畸形 JSON、null 字面量、缺少 type、未知 type —— 告警并跳过，不抛异常避免死循环
        for (String poison : new String[]{
                null,
                "   ",
                "{broken-json",
                "null",
                "{\"userId\":\"u1\",\"teamId\":\"t1\"}",
                "{\"type\":\"unknown_type\",\"userId\":\"u1\",\"teamId\":\"t1\",\"activityId\":100123,\"orderId\":\"o1\"}"
        }) {
            Assertions.assertDoesNotThrow(() -> listener.listener(poison),
                    "不可重试毒消息不应抛出异常导致无死信队列死循环: " + poison);
        }
        verifyNoInteractions(redisService);

        // 可恢复基础设施异常：必须向外抛出触发 RabbitMQ 重试
        when(redisService.setNx("group_buy_market_refund_lock_o_retry", 30L, TimeUnit.DAYS))
                .thenThrow(new RuntimeException("Redis connection refused"));
        String validMsg = JSON.toJSONString(TeamRefundSuccessBO.builder()
                .type(RefundType.UNPAID_UNLOCK.getCode())
                .userId("u1")
                .teamId("t1")
                .activityId(100123L)
                .orderId("o_retry")
                .build());
        RuntimeException thrown = Assertions.assertThrows(RuntimeException.class,
                () -> listener.listener(validMsg));
        Assertions.assertTrue(thrown.getMessage().contains("Redis connection refused"));
    }

    @Test
    public void test_luaFormulaStockCycleAndLockResponseTeamId() throws Exception {
        // 1. 内存模拟真实 OCCUPY_TEAM_STOCK_LUA 公式 + SETNX + 带 TTL 的 INCR
        Map<String, Long> counters = new HashMap<>();
        Set<String> locks = new HashSet<>();

        when(redisService.evalLong(anyString(), anyList(), any(), any())).thenAnswer(invocation -> {
            List<Object> keys = invocation.getArgument(1);
            String stockKey = String.valueOf(keys.get(0));
            String recoveryKey = String.valueOf(keys.get(1));
            Object targetArg = invocation.getArgument(2);
            long target = Long.parseLong(String.valueOf(targetArg));

            long current = counters.getOrDefault(stockKey, 0L);
            long recovery = counters.getOrDefault(recoveryKey, 0L);
            if ((current + 2L) > (target + recovery)) {
                return -1L;
            }
            long nextStock = current + 1L;
            counters.put(stockKey, nextStock);
            return nextStock + 1L;
        });
        when(redisService.setNx(anyString(), anyLong(), any(TimeUnit.class))).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            return locks.add(key);
        });
        when(redisService.incr(anyString(), anyLong(), any(TimeUnit.class))).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            long next = counters.getOrDefault(key, 0L) + 1L;
            counters.put(key, next);
            return next;
        });

        Long activityId = 100123L;
        String teamId = "88400607";
        int target = 3;
        int validTime = 15;

        // 3 人团：U1 开团占 1 席，U2/U3 参团预占成功，U4 被 Lua 精准拒绝
        Assertions.assertTrue(realTradeRepository.occupyTeamStock(activityId, teamId, target, validTime));
        Assertions.assertTrue(realTradeRepository.occupyTeamStock(activityId, teamId, target, validTime));
        Assertions.assertFalse(realTradeRepository.occupyTeamStock(activityId, teamId, target, validTime),
                "满团后第 4 人必须被 Lua 预占公式拒绝");

        // U3 退单 MQ 消费恢复 1 个名额；重复消费同一 orderId 幂等跳过
        String refundMsg = JSON.toJSONString(TeamRefundSuccessBO.builder()
                .type(RefundType.UNPAID_UNLOCK.getCode())
                .userId("xfg403")
                .teamId(teamId)
                .activityId(activityId)
                .orderId("360158010927")
                .build());
        listener.listener(refundMsg);
        listener.listener(refundMsg);

        Assertions.assertEquals(Long.valueOf(1L),
                counters.get(TradeRepository.generateRecoveryTeamStockKey(activityId, teamId)),
                "重复消费退单 MQ 后 _recovery 只能递增一次");

        // U4 再次参团成功补位（获得新序号 4，不撞旧序号 2/3），U5 继续被拒绝
        Assertions.assertTrue(realTradeRepository.occupyTeamStock(activityId, teamId, target, validTime),
                "退单恢复后第 4 人应能成功补位");
        Assertions.assertTrue(locks.contains("group_buy_market_team_stock_100123_88400607_4"));
        Assertions.assertFalse(realTradeRepository.occupyTeamStock(activityId, teamId, target, validTime),
                "补位再次满团后第 5 人必须被拒绝");

        // 2. 验证正向锁单返回补齐 teamId（新开团 & CREATE 幂等复用双路径）
        PayActivity payActivity = PayActivity.builder()
                .activityId(activityId)
                .activityName("测试拼团")
                .startTime(new Date(System.currentTimeMillis() - 60_000L))
                .endTime(new Date(System.currentTimeMillis() + 60_000L))
                .targetCount(target)
                .validTime(validTime)
                .build();
        PayDiscount payDiscount = PayDiscount.builder()
                .source("s01").channel("c01").goodsId("9890001")
                .originalPrice(new BigDecimal("100")).deductionPrice(new BigDecimal("20")).payPrice(new BigDecimal("80"))
                .outTradeNo("out_new_01")
                .notifyConfig(NotifyConfigBO.builder().notifyType(NotifyType.MQ).build())
                .build();
        MarketPayOrderBO created = realTradeRepository.lockMarketPayOrder("xfg401", payActivity, payDiscount, 0);
        Assertions.assertNotNull(created.getTeamId(), "新开团 lockMarketPayOrder 必须回传生成的 teamId");
        Assertions.assertEquals(8, created.getTeamId().length());

        TradeRepository mockRepo = Mockito.mock(TradeRepository.class);
        TradeServiceImpl tradeService = new TradeServiceImpl();
        ReflectionTestUtils.setField(tradeService, "repository", mockRepo);
        ReflectionTestUtils.setField(tradeService, "marketService", Mockito.mock(IMarketService.class));
        ReflectionTestUtils.setField(tradeService, "tradeTaskService", Mockito.mock(ITradeTaskService.class));

        when(mockRepo.queryMarketPayOrderByOutTradeNo("xfg401", "out_new_01")).thenReturn(
                MarketPayOrderBO.builder()
                        .teamId(created.getTeamId())
                        .orderId(created.getOrderId())
                        .originalPrice(new BigDecimal("100"))
                        .deductionPrice(new BigDecimal("20"))
                        .payPrice(new BigDecimal("80"))
                        .tradeOrderStatus(TradeOrderStatus.CREATE)
                        .build());

        LockMarketPayOrderRequestDTO lockReq = new LockMarketPayOrderRequestDTO();
        lockReq.setUserId("xfg401");
        lockReq.setActivityId(activityId);
        lockReq.setGoodsId("9890001");
        lockReq.setSource("s01");
        lockReq.setChannel("c01");
        lockReq.setOutTradeNo("out_new_01");

        LockMarketPayOrderResponseDTO resp = tradeService.lockMarketPayOrder(lockReq);
        Assertions.assertEquals(created.getTeamId(), resp.getTeamId(),
                "LockMarketPayOrderResponseDTO 必须透传 teamId");
    }

}
