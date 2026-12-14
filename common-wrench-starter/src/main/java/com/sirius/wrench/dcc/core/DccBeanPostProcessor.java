package com.sirius.wrench.dcc.core;

import com.sirius.wrench.dcc.annotation.DCCValue;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

import java.lang.reflect.Field;

/**
 * Spring Bean 后置处理器：在每个 Bean 初始化完成后扫描 @DCCValue 字段。
 * <p>
 * 采用 {@link ObjectProvider} 延迟获取 {@link DccConfigManager}：
 * 只有当某个 Bean 确实包含 @DCCValue 注解时才触发 DccConfigManager / RedissonClient 的获取，
 * 避免在 Spring 早期注册基础设施 Bean 阶段触发过早实例化（BeanPostProcessor 经典避坑做法）。
 */
public class DccBeanPostProcessor implements BeanPostProcessor {

    private final ObjectProvider<DccConfigManager> dccConfigManagerProvider;

    public DccBeanPostProcessor(ObjectProvider<DccConfigManager> dccConfigManagerProvider) {
        this.dccConfigManagerProvider = dccConfigManagerProvider;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        if (!hasDccValueField(bean)) {
            return bean;
        }
        DccConfigManager manager = dccConfigManagerProvider.getIfAvailable();
        if (manager == null) {
            return bean;
        }
        return manager.registerAndInit(bean);
    }

    private boolean hasDccValueField(Object bean) {
        Class<?> targetClass = AopUtils.isAopProxy(bean) ? AopUtils.getTargetClass(bean) : bean.getClass();
        for (Field field : targetClass.getDeclaredFields()) {
            if (field.isAnnotationPresent(DCCValue.class)) {
                return true;
            }
        }
        return false;
    }
}
