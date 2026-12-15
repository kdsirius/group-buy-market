package com.sirius.wrench.ratelimiter.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 限流维度 Key 解析器。
 * <p>
 * 支持三种声明方式：
 * 1. {@code "all"} 或空白：按接口维度全局限流；
 * 2. 以 {@code "#"} 开头的 SpEL 表达式（如 {@code "#request.userId"} 或 {@code "#p0.userId"}）：使用 Spring SpEL 求值；
 * 3. 普通属性名（如 {@code "userId"}）：先按方法参数名精准匹配，再按入参对象字段（含父类字段）反射取值并缓存 Field 句柄。
 * <p>
 * 当提取失败或值为空白时回退为 {@code "all"}，避免恶意空参绕过限流。
 */
public class RateLimiterKeyResolver {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterKeyResolver.class);

    public static final String ALL_KEY = "all";

    private final ParameterNameDiscoverer parameterNameDiscoverer = new DefaultParameterNameDiscoverer();
    private final ExpressionParser expressionParser = new SpelExpressionParser();
    private final Map<String, Expression> expressionCache = new ConcurrentHashMap<>();
    private final Map<String, Optional<Field>> fieldCache = new ConcurrentHashMap<>();

    /**
     * 根据注解配置的 key 表达式与方法入参解析限流维度值。
     */
    public String resolveKey(String keyExpression, Method method, Object[] args) {
        if (keyExpression == null || keyExpression.trim().isEmpty()) {
            return ALL_KEY;
        }
        String trimmedKey = keyExpression.trim();
        if (ALL_KEY.equalsIgnoreCase(trimmedKey)) {
            return ALL_KEY;
        }
        if (args == null || args.length == 0) {
            return ALL_KEY;
        }

        if (trimmedKey.startsWith("#")) {
            return resolveBySpel(trimmedKey, method, args);
        }
        return resolveByNameOrField(trimmedKey, method, args);
    }

    private String resolveBySpel(String spelExpression, Method method, Object[] args) {
        try {
            Expression expression = expressionCache.computeIfAbsent(spelExpression, expressionParser::parseExpression);
            EvaluationContext context = buildEvaluationContext(method, args);
            Object value = expression.getValue(context);
            return normalizeOrFallback(value, spelExpression, method);
        } catch (Exception e) {
            log.warn("限流 SpEL 表达式求值失败，回退为 all，method={} expr={}", method.getName(), spelExpression, e);
            return ALL_KEY;
        }
    }

    private EvaluationContext buildEvaluationContext(Method method, Object[] args) {
        StandardEvaluationContext context = new StandardEvaluationContext();
        String[] paramNames = parameterNameDiscoverer.getParameterNames(method);
        for (int i = 0; i < args.length; i++) {
            context.setVariable("p" + i, args[i]);
            context.setVariable("a" + i, args[i]);
            if (paramNames != null && i < paramNames.length && paramNames[i] != null) {
                context.setVariable(paramNames[i], args[i]);
            }
        }
        return context;
    }

    private String resolveByNameOrField(String attrName, Method method, Object[] args) {
        // 1. 优先按方法参数名精准匹配（避免多 String 参数场景盲取第一个参数）
        String[] paramNames = parameterNameDiscoverer.getParameterNames(method);
        if (paramNames != null) {
            for (int i = 0; i < paramNames.length && i < args.length; i++) {
                if (attrName.equals(paramNames[i])) {
                    return normalizeOrFallback(args[i], attrName, method);
                }
            }
        }

        // 2. 从复杂入参对象中反射查找同名字段（支持继承链，带缓存）
        for (Object arg : args) {
            if (arg == null || isSimpleValueType(arg.getClass())) {
                continue;
            }
            Optional<Field> fieldOpt = findFieldCached(arg.getClass(), attrName);
            if (!fieldOpt.isPresent()) {
                continue;
            }
            try {
                Field field = fieldOpt.get();
                Object value = field.get(arg);
                return normalizeOrFallback(value, attrName, method);
            } catch (IllegalAccessException e) {
                log.warn("限流反射读取字段失败，method={} attr={}", method.getName(), attrName, e);
            }
        }

        log.warn("未从方法入参中提取到限流维度值，回退为 all，method={} key={}", method.getName(), attrName);
        return ALL_KEY;
    }

    private Optional<Field> findFieldCached(Class<?> clazz, String fieldName) {
        String cacheKey = clazz.getName() + "#" + fieldName;
        return fieldCache.computeIfAbsent(cacheKey, k -> {
            Class<?> current = clazz;
            while (current != null && current != Object.class) {
                try {
                    Field field = current.getDeclaredField(fieldName);
                    field.setAccessible(true);
                    return Optional.of(field);
                } catch (NoSuchFieldException ignored) {
                    current = current.getSuperclass();
                }
            }
            return Optional.empty();
        });
    }

    private boolean isSimpleValueType(Class<?> clazz) {
        return clazz.isPrimitive()
                || CharSequence.class.isAssignableFrom(clazz)
                || Number.class.isAssignableFrom(clazz)
                || Boolean.class == clazz
                || Character.class == clazz
                || Enum.class.isAssignableFrom(clazz);
    }

    private String normalizeOrFallback(Object value, String keyExpr, Method method) {
        if (value == null) {
            log.warn("限流维度值为 null，回退为 all，method={} key={}", method.getName(), keyExpr);
            return ALL_KEY;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            log.warn("限流维度值为空字符串，回退为 all，method={} key={}", method.getName(), keyExpr);
            return ALL_KEY;
        }
        return text;
    }
}
