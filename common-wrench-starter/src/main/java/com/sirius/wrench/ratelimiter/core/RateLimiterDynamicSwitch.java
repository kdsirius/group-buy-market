package com.sirius.wrench.ratelimiter.core;

import com.sirius.wrench.dcc.annotation.DCCValue;

/**
 * 动态限流全局开关持有 Bean。
 * <p>
 * 为什么单独拆成普通 Bean，而不是把 {@code @DCCValue} 直接写在 {@code Advisor} / {@code MethodInterceptor} 上？
 * 因为 Spring 的自动代理创建器会在容器极早期提前实例化基础设施 {@code Advisor}，可能绕过自定义 {@code BeanPostProcessor}；
 * 将动态开关抽为独立普通 Bean 并通过 {@code ObjectProvider} 懒读取，可确保 {@code DccBeanPostProcessor}
 * 稳定扫描并完成 Redis 初始化与 Pub/Sub 热更新绑定，同时在未启用 DCC 的服务中自动降级为本地默认值。
 */
public class RateLimiterDynamicSwitch {

    public static final String SWITCH_OPEN = "open";

    /**
     * 动态限流总开关：open 开启限流，close 关闭限流。
     * 使用 volatile 保证 Redisson 监听线程热更新后对所有请求线程立即可见。
     */
    @DCCValue("rateLimiterSwitch:open")
    private volatile String rateLimiterSwitch;

    public RateLimiterDynamicSwitch(String defaultSwitch) {
        if (defaultSwitch == null || defaultSwitch.trim().isEmpty()) {
            this.rateLimiterSwitch = SWITCH_OPEN;
        } else {
            this.rateLimiterSwitch = defaultSwitch.trim();
        }
    }

    /**
     * 当前是否开启限流拦截。
     */
    public boolean isOpen() {
        return SWITCH_OPEN.equalsIgnoreCase(rateLimiterSwitch);
    }

    public String getRateLimiterSwitch() {
        return rateLimiterSwitch;
    }
}
