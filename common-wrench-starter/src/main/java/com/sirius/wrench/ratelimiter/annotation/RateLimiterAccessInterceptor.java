package com.sirius.wrench.ratelimiter.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 方法级动态限流注解。
 * <p>
 * 配合 {@code common-wrench-starter} 的自动装配能力，为标注方法提供：
 * 1. 与 DCC 联动的全局热开关（{@code rateLimiterSwitch=open/close}）；
 * 2. 基于 Guava {@code RateLimiter} 的单机非阻塞令牌桶限流；
 * 3. 基于有界本地缓存的违规黑名单拦截；
 * 4. 触发限流或命中黑名单时的同类降级回调（{@link #fallbackMethod()}）。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@Documented
public @interface RateLimiterAccessInterceptor {

    /**
     * 限流维度键：
     * <ul>
     *     <li>{@code "all"}：按接口方法维度全局限流；</li>
     *     <li>普通属性名（如 {@code "userId"}）：从方法参数名或入参对象字段中提取维度值；</li>
     *     <li>以 {@code "#"} 开头的 SpEL 表达式（如 {@code "#request.userId"}）：按 SpEL 求值提取维度值。</li>
     * </ul>
     */
    String key() default "all";

    /**
     * 每秒允许通过的请求速率（令牌桶 QPS，必须大于 0）。
     */
    double permitsPerSecond();

    /**
     * 触发黑名单拦截的累计限流次数阈值：
     * <ul>
     *     <li>{@code <= 0}：不启用黑名单，仅做令牌桶限流；</li>
     *     <li>{@code > 0}：同一维度累计被令牌桶拒绝达到该次数后，在黑名单窗口期内直接降级拦截。</li>
     * </ul>
     */
    int blacklistCount() default 0;

    /**
     * 被限流或命中黑名单后的降级回调方法名（需定义在同一目标类中，参数列表与原方法保持一致）。
     */
    String fallbackMethod();
}
