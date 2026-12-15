package com.sirius.wrench.ratelimiter.core;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.util.concurrent.RateLimiter;
import com.sirius.wrench.ratelimiter.annotation.RateLimiterAccessInterceptor;
import com.sirius.wrench.ratelimiter.config.RateLimiterProperties;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 动态限流核心方法拦截器（Spring 原生 {@link MethodInterceptor}）。
 * <p>
 * 拦截流程：
 * 1. 检查 DCC 动态总开关（关闭时直接放行，零额外开销）；
 * 2. 提取限流维度值并拼接「目标类#方法签名」前缀，确保不同接口的令牌桶与黑名单严格隔离；
 * 3. 若启用黑名单且该维度违规次数已达到阈值，直接走同类降级回调；
 * 4. 从有界 Guava 缓存获取该维度的 {@link RateLimiter} 并执行非阻塞 {@code tryAcquire()}；
 * 5. 取令牌失败时，若启用黑名单则用 {@link AtomicLong} 原子递增违规计数，并执行降级回调；
 * 6. 取令牌成功则放行执行原方法。
 */
public class RateLimiterMethodInterceptor implements MethodInterceptor {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterMethodInterceptor.class);

    private final RateLimiterProperties properties;
    private final ObjectProvider<RateLimiterDynamicSwitch> dynamicSwitchProvider;
    private final RateLimiterKeyResolver keyResolver;

    /**
     * 单机令牌桶缓存：按最近访问时间过期 + 上限淘汰，避免活跃用户每分钟被重置桶或随机 Key 导致 OOM。
     */
    private final Cache<String, RateLimiter> rateLimiterCache;

    /**
     * 违规黑名单计数缓存：按写入时间过期 + 上限淘汰，值为 AtomicLong 保证高并发原子累加。
     */
    private final Cache<String, AtomicLong> blacklistCache;

    /**
     * 降级回调方法句柄缓存，避免每次限流都重复反射扫描类层级。
     */
    private final Map<String, Method> fallbackMethodCache = new ConcurrentHashMap<>();

    public RateLimiterMethodInterceptor(
            RateLimiterProperties properties,
            ObjectProvider<RateLimiterDynamicSwitch> dynamicSwitchProvider,
            RateLimiterKeyResolver keyResolver) {
        this.properties = properties;
        this.dynamicSwitchProvider = dynamicSwitchProvider;
        this.keyResolver = keyResolver;

        long limiterExpireMinutes = Math.max(1L, properties.getLimiterExpireMinutes());
        long limiterMaxSize = Math.max(100L, properties.getLimiterMaxSize());
        long blacklistExpireHours = Math.max(1L, properties.getBlacklistExpireHours());
        long blacklistMaxSize = Math.max(100L, properties.getBlacklistMaxSize());

        this.rateLimiterCache = CacheBuilder.newBuilder()
                .expireAfterAccess(limiterExpireMinutes, TimeUnit.MINUTES)
                .maximumSize(limiterMaxSize)
                .build();
        this.blacklistCache = CacheBuilder.newBuilder()
                .expireAfterWrite(blacklistExpireHours, TimeUnit.HOURS)
                .maximumSize(blacklistMaxSize)
                .build();
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        Object target = invocation.getThis();
        Method method = invocation.getMethod();
        Class<?> targetClass = target != null ? AopUtils.getTargetClass(target) : method.getDeclaringClass();
        Method specificMethod = AopUtils.getMostSpecificMethod(method, targetClass);

        RateLimiterAccessInterceptor annotation = resolveAnnotation(specificMethod, method);
        if (annotation == null) {
            return invocation.proceed();
        }

        // 1. DCC 动态总开关判断：非 open 时直接放行
        RateLimiterDynamicSwitch dynamicSwitch = dynamicSwitchProvider.getIfAvailable();
        if (dynamicSwitch != null && !dynamicSwitch.isOpen()) {
            return invocation.proceed();
        }

        double permitsPerSecond = annotation.permitsPerSecond();
        if (permitsPerSecond <= 0.0d) {
            throw new IllegalArgumentException(
                    "方法 " + targetClass.getSimpleName() + "." + specificMethod.getName()
                            + " 的 @RateLimiterAccessInterceptor.permitsPerSecond 必须大于 0");
        }

        // 2. 提取维度值，并拼接方法前缀实现多接口间令牌桶与黑名单严格隔离
        String attrValue = keyResolver.resolveKey(annotation.key(), specificMethod, invocation.getArguments());
        String compositeKey = buildMethodKey(targetClass, specificMethod) + ":" + attrValue;

        // 3. 黑名单前置拦截（>= blacklistCount 立即降级，不再消耗令牌）
        int blacklistThreshold = annotation.blacklistCount();
        if (blacklistThreshold > 0) {
            AtomicLong violationCounter = blacklistCache.getIfPresent(compositeKey);
            if (violationCounter != null && violationCounter.get() >= blacklistThreshold) {
                log.info("限流-黑名单拦截({}h) method={} attr={} count={}/{}",
                        properties.getBlacklistExpireHours(),
                        targetClass.getSimpleName() + "#" + specificMethod.getName(),
                        attrValue,
                        violationCounter.get(),
                        blacklistThreshold);
                return invokeFallback(target, targetClass, specificMethod, invocation.getArguments(), annotation.fallbackMethod());
            }
        }

        // 4. 原子获取或创建单机令牌桶，执行非阻塞 tryAcquire（绝不阻塞 Web 容器线程）
        RateLimiter rateLimiter = rateLimiterCache.get(compositeKey, () -> RateLimiter.create(permitsPerSecond));
        if (!rateLimiter.tryAcquire()) {
            if (blacklistThreshold > 0) {
                long currentCount = blacklistCache.get(compositeKey, () -> new AtomicLong(0L)).incrementAndGet();
                log.info("限流-令牌不足拦截 method={} attr={} blacklistCount={}/{}",
                        targetClass.getSimpleName() + "#" + specificMethod.getName(),
                        attrValue,
                        currentCount,
                        blacklistThreshold);
            } else {
                log.info("限流-令牌不足拦截 method={} attr={}",
                        targetClass.getSimpleName() + "#" + specificMethod.getName(),
                        attrValue);
            }
            return invokeFallback(target, targetClass, specificMethod, invocation.getArguments(), annotation.fallbackMethod());
        }

        // 5. 获取令牌成功，放行执行原方法
        return invocation.proceed();
    }

    private RateLimiterAccessInterceptor resolveAnnotation(Method specificMethod, Method declaredMethod) {
        RateLimiterAccessInterceptor annotation = AnnotatedElementUtils.findMergedAnnotation(
                specificMethod, RateLimiterAccessInterceptor.class);
        if (annotation == null && specificMethod != declaredMethod) {
            annotation = AnnotatedElementUtils.findMergedAnnotation(
                    declaredMethod, RateLimiterAccessInterceptor.class);
        }
        return annotation;
    }

    private String buildMethodKey(Class<?> targetClass, Method method) {
        StringBuilder sb = new StringBuilder(targetClass.getName())
                .append('#')
                .append(method.getName())
                .append('(');
        Class<?>[] parameterTypes = method.getParameterTypes();
        for (int i = 0; i < parameterTypes.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(parameterTypes[i].getSimpleName());
        }
        sb.append(')');
        return sb.toString();
    }

    private Object invokeFallback(
            Object target,
            Class<?> targetClass,
            Method originalMethod,
            Object[] args,
            String fallbackMethodName) throws Throwable {
        if (fallbackMethodName == null || fallbackMethodName.trim().isEmpty()) {
            throw new IllegalStateException(
                    "方法 " + targetClass.getSimpleName() + "." + originalMethod.getName()
                            + " 触发限流，但未配置有效的 fallbackMethod");
        }
        String trimmedFallback = fallbackMethodName.trim();
        Method fallbackMethod = resolveFallbackMethod(targetClass, trimmedFallback, originalMethod.getParameterTypes());
        try {
            return fallbackMethod.invoke(target, args);
        } catch (InvocationTargetException e) {
            // 解包反射异常，还原降级方法抛出的真实异常与堆栈
            throw e.getTargetException();
        }
    }

    private Method resolveFallbackMethod(Class<?> targetClass, String fallbackMethodName, Class<?>[] parameterTypes) {
        StringBuilder cacheKeyBuilder = new StringBuilder(targetClass.getName())
                .append('#')
                .append(fallbackMethodName)
                .append('(');
        for (int i = 0; i < parameterTypes.length; i++) {
            if (i > 0) {
                cacheKeyBuilder.append(',');
            }
            cacheKeyBuilder.append(parameterTypes[i].getName());
        }
        cacheKeyBuilder.append(')');

        return fallbackMethodCache.computeIfAbsent(cacheKeyBuilder.toString(), k -> {
            Class<?> current = targetClass;
            while (current != null && current != Object.class) {
                try {
                    Method found = current.getDeclaredMethod(fallbackMethodName, parameterTypes);
                    found.setAccessible(true);
                    return found;
                } catch (NoSuchMethodException ignored) {
                    current = current.getSuperclass();
                }
            }
            throw new IllegalStateException(
                    "未在类 " + targetClass.getName() + " 中找到匹配签名的限流降级方法: " + fallbackMethodName);
        });
    }
}
