package com.sirius.test.service.trade;

import com.sirius.model.bo.NotifyTaskBO;
import com.sirius.model.bo.TeamRefundSuccessBO;
import com.sirius.model.bo.TradeRefundOrderBO;
import com.sirius.model.enums.RefundType;
import com.sirius.repository.TradeRepository;
import com.sirius.service.trade.ITradeTaskService;
import com.sirius.service.trade.refund.AbstractRefundOrderStrategy;
import com.sirius.service.trade.refund.IRefundOrderStrategy;
import com.sirius.service.trade.refund.impl.Paid2RefundStrategy;
import com.sirius.service.trade.refund.impl.PaidTeam2RefundStrategy;
import com.sirius.service.trade.refund.impl.Unpaid2RefundStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.stereotype.Service;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ThreadPoolExecutor;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 44 / 2-30 退单策略模板方法抽象基类纯内存回归单元测试（零外部依赖，随 CI 自动执行）。
 */
public class RefundStrategyTemplateUnitTest {

    private TradeRepository tradeRepository;
    private ITradeTaskService tradeTaskService;
    private ThreadPoolExecutor threadPoolExecutor;

    @BeforeEach
    public void setUp() {
        tradeRepository = Mockito.mock(TradeRepository.class);
        tradeTaskService = Mockito.mock(ITradeTaskService.class);
        threadPoolExecutor = Mockito.mock(ThreadPoolExecutor.class);

        doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(0);
            runnable.run();
            return null;
        }).when(threadPoolExecutor).execute(any(Runnable.class));
    }

    @Test
    public void test_strategiesExtendAbstractBaseAndEliminateDuplicateFields() throws Exception {
        Set<String> baseFields = new HashSet<>(Arrays.asList(
                "tradeRepository", "tradeTaskService", "threadPoolExecutor"));
        for (String fieldName : baseFields) {
            Field field = AbstractRefundOrderStrategy.class.getDeclaredField(fieldName);
            Assertions.assertTrue(Modifier.isProtected(field.getModifiers()),
                    "基类公共依赖字段应为 protected: " + fieldName);
        }

        Class<?>[] strategyClasses = {
                Unpaid2RefundStrategy.class,
                Paid2RefundStrategy.class,
                PaidTeam2RefundStrategy.class
        };
        String[] expectedBeanNames = {
                RefundType.UNPAID_UNLOCK.getStrategy(),
                RefundType.PAID_UNFORMED.getStrategy(),
                RefundType.PAID_FORMED.getStrategy()
        };

        for (int i = 0; i < strategyClasses.length; i++) {
            Class<?> clazz = strategyClasses[i];
            Assertions.assertTrue(AbstractRefundOrderStrategy.class.isAssignableFrom(clazz),
                    clazz.getSimpleName() + " 必须继承 AbstractRefundOrderStrategy");
            Assertions.assertEquals(expectedBeanNames[i], clazz.getAnnotation(Service.class).value());

            // 子类严禁重复声明基类已沉淀的公共依赖字段
            for (Field declared : clazz.getDeclaredFields()) {
                Assertions.assertFalse(baseFields.contains(declared.getName()),
                        clazz.getSimpleName() + " 不应重复声明字段: " + declared.getName());
            }

            // 子类不得绕过基类 refundOrder 模板骨架
            Assertions.assertThrows(NoSuchMethodException.class,
                    () -> clazz.getDeclaredMethod("refundOrder", TradeRefundOrderBO.class),
                    clazz.getSimpleName() + " 应复用基类 refundOrder 模板方法，不应自行覆写");
        }
    }

    @Test
    public void test_templateMethodExecutesDoRefundBeforeAsyncNotify() throws Exception {
        Method templateMethod = AbstractRefundOrderStrategy.class.getDeclaredMethod(
                "refundOrder", TradeRefundOrderBO.class);
        Assertions.assertFalse(Modifier.isFinal(templateMethod.getModifiers()),
                "Spring Bean 模板方法不加 final 以兼容 CGLIB 代理与 Mockito spy");

        NotifyTaskBO task = NotifyTaskBO.builder()
                .teamId("t_tpl_01")
                .uuid("t_tpl_01_trade_unpaid2refund_o_tpl_01")
                .notifyMQ("topic.team_refund")
                .build();
        when(tradeTaskService.execNotifyJob(task)).thenReturn(Collections.singletonMap("successCount", 1));

        Runnable doRefundRecorder = Mockito.mock(Runnable.class);
        AbstractRefundOrderStrategy customStrategy = new AbstractRefundOrderStrategy() {
            @Override
            protected String refundDesc() {
                return "测试自定义退单场景";
            }

            @Override
            protected NotifyTaskBO doRefundOrder(TradeRefundOrderBO refundOrder) {
                doRefundRecorder.run();
                return task;
            }

            @Override
            public void reverseStock(TeamRefundSuccessBO teamRefundSuccess) {
            }
        };
        injectBaseDependencies(customStrategy);

        customStrategy.refundOrder(TradeRefundOrderBO.builder()
                .userId("u_tpl").teamId("t_tpl_01").orderId("o_tpl_01").activityId(100123L).build());

        InOrder order = inOrder(doRefundRecorder, threadPoolExecutor, tradeTaskService);
        order.verify(doRefundRecorder).run();
        order.verify(threadPoolExecutor).execute(any(Runnable.class));
        order.verify(tradeTaskService).execNotifyJob(task);
    }

    @Test
    public void test_templateMethodSkipsAsyncDispatchWhenNotifyTaskIsNull() {
        AbstractRefundOrderStrategy noTaskStrategy = new AbstractRefundOrderStrategy() {
            @Override
            protected String refundDesc() {
                return "无通知任务场景";
            }

            @Override
            protected NotifyTaskBO doRefundOrder(TradeRefundOrderBO refundOrder) {
                return null;
            }

            @Override
            public void reverseStock(TeamRefundSuccessBO teamRefundSuccess) {
            }
        };
        injectBaseDependencies(noTaskStrategy);

        noTaskStrategy.refundOrder(TradeRefundOrderBO.builder()
                .userId("u_null").teamId("t_null").orderId("o_null").activityId(100123L).build());

        verifyNoInteractions(threadPoolExecutor, tradeTaskService);
    }

    @Test
    public void test_asyncNotifyExceptionIsIsolatedAndNeverRethrown() throws Exception {
        NotifyTaskBO task = NotifyTaskBO.builder()
                .teamId("t_err_01")
                .uuid("t_err_01_trade_unpaid2refund_o_err_01")
                .build();
        when(tradeRepository.unpaid2Refund(any(TradeRefundOrderBO.class), Mockito.eq(-1))).thenReturn(task);
        when(tradeTaskService.execNotifyJob(task)).thenThrow(new RuntimeException("RabbitMQ channel closed"));

        Unpaid2RefundStrategy strategy = new Unpaid2RefundStrategy();
        injectBaseDependencies(strategy);

        Assertions.assertDoesNotThrow(() -> strategy.refundOrder(TradeRefundOrderBO.builder()
                        .userId("u_err").teamId("t_err_01").orderId("o_err_01").activityId(100123L).build()),
                "异步 MQ 派发失败绝不可回抛异常，否则会击穿已提交退单的异常隔离红线");

        verify(tradeTaskService, times(1)).execNotifyJob(task);
    }

    @Test
    public void test_unformedStrategiesReuseCommonDoReverseStockWithCanonicalKey() {
        Unpaid2RefundStrategy unpaidStrategy = new Unpaid2RefundStrategy();
        Paid2RefundStrategy paidStrategy = new Paid2RefundStrategy();
        injectBaseDependencies(unpaidStrategy);
        injectBaseDependencies(paidStrategy);

        unpaidStrategy.reverseStock(TeamRefundSuccessBO.builder()
                .type(RefundType.UNPAID_UNLOCK.getCode())
                .userId("u1").activityId(100123L).teamId("team_a").orderId("ord_1")
                .build());
        paidStrategy.reverseStock(TeamRefundSuccessBO.builder()
                .type(RefundType.PAID_UNFORMED.getCode())
                .userId("u2").activityId(100123L).teamId("team_b").orderId("ord_2")
                .build());

        verify(tradeRepository, times(1))
                .refund2AddRecovery("group_buy_market_team_stock_100123_team_a_recovery", "ord_1");
        verify(tradeRepository, times(1))
                .refund2AddRecovery("group_buy_market_team_stock_100123_team_b_recovery", "ord_2");
    }

    @Test
    public void test_paidFormedStrategySkipsReverseStockAndBaseKeepsReverseStockAbstract() throws Exception {
        // 基类本身不得提供 reverseStock 默认实现，强制所有子类显式声明是否恢复 Redis 锁单量
        Method reverseStockMethod = AbstractRefundOrderStrategy.class.getMethod(
                "reverseStock", TeamRefundSuccessBO.class);
        Assertions.assertTrue(Modifier.isAbstract(reverseStockMethod.getModifiers()),
                "AbstractRefundOrderStrategy 不得提供 reverseStock 默认实现，防止未来新增策略误恢复库存");
        Assertions.assertEquals(IRefundOrderStrategy.class, reverseStockMethod.getDeclaringClass());

        PaidTeam2RefundStrategy paidTeamStrategy = new PaidTeam2RefundStrategy();
        injectBaseDependencies(paidTeamStrategy);

        paidTeamStrategy.reverseStock(TeamRefundSuccessBO.builder()
                .type(RefundType.PAID_FORMED.getCode())
                .userId("u3").activityId(100123L).teamId("team_c").orderId("ord_3")
                .build());

        verifyNoInteractions(tradeRepository);
    }

    private void injectBaseDependencies(AbstractRefundOrderStrategy strategy) {
        ReflectionTestUtils.setField(strategy, "tradeRepository", tradeRepository);
        ReflectionTestUtils.setField(strategy, "tradeTaskService", tradeTaskService);
        ReflectionTestUtils.setField(strategy, "threadPoolExecutor", threadPoolExecutor);
    }

}
