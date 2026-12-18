package com.sirius.wrench.ratelimiter.config;

import com.google.common.util.concurrent.RateLimiter;
import com.sirius.wrench.ratelimiter.annotation.RateLimiterAccessInterceptor;
import com.sirius.wrench.ratelimiter.core.RateLimiterDynamicSwitch;
import com.sirius.wrench.ratelimiter.core.RateLimiterKeyResolver;
import com.sirius.wrench.ratelimiter.core.RateLimiterMethodInterceptor;
import org.aopalliance.intercept.MethodInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.Advisor;
import org.springframework.aop.Pointcut;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Role;
import org.springframework.core.Ordered;

/**
 * 动态限流组件 Spring Boot 自动装配入口。
 * <p>
 * 设计亮点：
 * 1. 基于 Spring 原生 {@link MethodInterceptor} + {@link AnnotationMatchingPointcut} + {@link DefaultPointcutAdvisor}
 *    实现方法级拦截（与 {@code @Transactional} / {@code @Cacheable} 同源），零 AspectJ 依赖；
 * 2. 必须给拦截器与 Advisor 标注 {@code @Role(BeanDefinition.ROLE_INFRASTRUCTURE)}：
 *    在无 AspectJ 环境下 Spring Boot 自动注册的是 {@code InfrastructureAdvisorAutoProxyCreator}，
 *    它只认基础设施角色的 Advisor，缺少该注解会导致限流代理静默失效；
 * 3. 与 DCC 模块弱耦合：不强求 {@code RedissonClient}，有 DCC 时通过 {@link RateLimiterDynamicSwitch}
 *    自动接管热更新，无 DCC 时按 {@link RateLimiterProperties#getDefaultSwitch()} 本地独立运行。
 */
@AutoConfiguration(after = AopAutoConfiguration.class)
@ConditionalOnClass({RateLimiter.class, MethodInterceptor.class})
@ConditionalOnProperty(prefix = "sirius.wrench.rate-limiter", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(RateLimiterProperties.class)
public class RateLimiterAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean
    public RateLimiterDynamicSwitch rateLimiterDynamicSwitch(RateLimiterProperties properties) {
        return new RateLimiterDynamicSwitch(properties.getDefaultSwitch());
    }

    @Bean
    @ConditionalOnMissingBean
    public RateLimiterKeyResolver rateLimiterKeyResolver() {
        return new RateLimiterKeyResolver();
    }

    @Bean
    @ConditionalOnMissingBean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    public RateLimiterMethodInterceptor rateLimiterMethodInterceptor(
            RateLimiterProperties properties,
            ObjectProvider<RateLimiterDynamicSwitch> dynamicSwitchProvider,
            RateLimiterKeyResolver keyResolver) {
        return new RateLimiterMethodInterceptor(properties, dynamicSwitchProvider, keyResolver);
    }

    @Bean(name = "rateLimiterPointcutAdvisor")
    @ConditionalOnMissingBean(name = "rateLimiterPointcutAdvisor")
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    public Advisor rateLimiterPointcutAdvisor(RateLimiterMethodInterceptor rateLimiterMethodInterceptor) {
        Pointcut pointcut = new AnnotationMatchingPointcut(null, RateLimiterAccessInterceptor.class, true);
        DefaultPointcutAdvisor advisor = new DefaultPointcutAdvisor(pointcut, rateLimiterMethodInterceptor);
        advisor.setOrder(Ordered.HIGHEST_PRECEDENCE + 100);
        log.info("动态限流组件自动装配完成（Spring 原生 Advisor 模式，无需 AspectJ）");
        return advisor;
    }
}
