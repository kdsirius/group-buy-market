package com.sirius.wrench.dcc.core;

import com.sirius.wrench.dcc.annotation.DCCValue;
import com.sirius.wrench.dcc.config.DccProperties;
import com.sirius.wrench.dcc.model.DccConfigMessage;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.aop.support.AopUtils;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 动态配置中心核心管理器。
 * <p>
 * 职责：
 * 1. 启动期扫描带 {@link DCCValue} 的 Bean 字段，与 Redis 对齐初始值并完成反射注入；
 * 2. 登记「Redis Key -> (目标对象, Field)」绑定表（支持同一 Key 绑定多个 Bean，且不再要求配置键与 Java 字段名强制同名）；
 * 3. 运行期接收 Pub/Sub 推送的 {@link DccConfigMessage}，持久化新值到 Redis 并热更新内存中所有绑定字段。
 */
public class DccConfigManager {

    private static final Logger log = LoggerFactory.getLogger(DccConfigManager.class);

    private final DccProperties properties;
    private final RedissonClient redissonClient;
    private final Map<String, List<FieldBinding>> bindingMap = new ConcurrentHashMap<>();

    public DccConfigManager(DccProperties properties, RedissonClient redissonClient) {
        this.properties = properties;
        this.redissonClient = redissonClient;
    }

    /**
     * 扫描目标 Bean 中所有标注了 @DCCValue 的字段，完成初始化赋值与本地注册。
     */
    public Object registerAndInit(Object bean) {
        Class<?> targetClass = bean.getClass();
        Object targetObject = bean;
        if (AopUtils.isAopProxy(bean)) {
            targetClass = AopUtils.getTargetClass(bean);
            Object singletonTarget = AopProxyUtils.getSingletonTarget(bean);
            if (singletonTarget != null) {
                targetObject = singletonTarget;
            }
        }

        Field[] fields = targetClass.getDeclaredFields();
        for (Field field : fields) {
            if (!field.isAnnotationPresent(DCCValue.class)) {
                continue;
            }

            DCCValue dccValue = field.getAnnotation(DCCValue.class);
            String rawValue = dccValue.value();
            if (isBlank(rawValue)) {
                throw new IllegalArgumentException(
                        field.getDeclaringClass().getSimpleName() + "." + field.getName()
                                + " 的 @DCCValue 不能为空，请按「key:defaultValue」格式配置");
            }

            // 限制 split 为 2 段，避免默认值本身包含冒号（如 URL 或 host:port）时被误切分
            String[] parts = rawValue.split(":", 2);
            String attribute = parts[0].trim();
            String defaultValue = parts.length == 2 ? parts[1] : null;
            if (isBlank(attribute) || isBlank(defaultValue)) {
                throw new IllegalArgumentException(
                        "DCC 配置项非法（必须包含配置键与默认值）：" + rawValue);
            }

            String redisKey = properties.buildConfigKey(attribute);
            String finalValue = loadOrInitRedisValue(redisKey, defaultValue);
            injectFieldValue(targetObject, field, finalValue);

            bindingMap.computeIfAbsent(redisKey, k -> new CopyOnWriteArrayList<>())
                    .add(new FieldBinding(targetObject, field));

            log.info("DCC 配置初始化完成 key={} field={} value={}",
                    redisKey, targetClass.getSimpleName() + "." + field.getName(), finalValue);
        }
        return bean;
    }

    /**
     * 响应 Redis Pub/Sub 配置变更通知：校验已注册 Key、回写 Redis 并热更新所有绑定的内存字段。
     */
    public void adjustAttributeValue(DccConfigMessage message) {
        if (message == null || isBlank(message.getAttribute()) || message.getValue() == null) {
            log.warn("忽略非法 DCC 变更消息: {}", message);
            return;
        }

        String attribute = message.getAttribute().trim();
        String newValue = message.getValue();
        String redisKey = properties.buildConfigKey(attribute);

        RBucket<Object> bucket = redissonClient.getBucket(redisKey);
        if (!bucket.isExists()) {
            log.warn("忽略未初始化的 DCC 配置变更 key={} value={}", redisKey, newValue);
            return;
        }
        bucket.set(newValue);

        List<FieldBinding> bindings = bindingMap.get(redisKey);
        if (bindings == null || bindings.isEmpty()) {
            return;
        }

        for (FieldBinding binding : bindings) {
            injectFieldValue(binding.targetObject, binding.field, newValue);
            log.info("DCC 动态配置热更新成功 key={} field={} value={}",
                    redisKey,
                    binding.field.getDeclaringClass().getSimpleName() + "." + binding.field.getName(),
                    newValue);
        }
    }

    private String loadOrInitRedisValue(String redisKey, String defaultValue) {
        RBucket<Object> bucket = redissonClient.getBucket(redisKey);
        if (!bucket.isExists()) {
            bucket.set(defaultValue);
            return defaultValue;
        }
        Object existing = bucket.get();
        return existing == null ? defaultValue : String.valueOf(existing);
    }

    private void injectFieldValue(Object targetObject, Field field, String value) {
        boolean accessible = field.isAccessible();
        try {
            field.setAccessible(true);
            field.set(targetObject, value);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(
                    "DCC 反射写入字段失败: " + field.getDeclaringClass().getName() + "." + field.getName(), e);
        } finally {
            field.setAccessible(accessible);
        }
    }

    private boolean isBlank(String str) {
        return str == null || str.trim().isEmpty();
    }

    private static final class FieldBinding {
        private final Object targetObject;
        private final Field field;

        private FieldBinding(Object targetObject, Field field) {
            this.targetObject = targetObject;
            this.field = field;
        }
    }
}
