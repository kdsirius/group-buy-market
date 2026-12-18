package com.sirius.wrench.dcc.config;

import com.sirius.wrench.dcc.core.DccBeanPostProcessor;
import com.sirius.wrench.dcc.core.DccConfigManager;
import com.sirius.wrench.dcc.core.DccConfigPublisher;
import com.sirius.wrench.dcc.model.DccConfigMessage;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * 动态配置中心（DCC）Spring Boot 自动装配入口。
 * <p>
 * 通过 {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports} 注册，
 * 当宿主服务满足以下条件时自动生效：
 * 1. 类路径存在 RedissonClient（@ConditionalOnClass）；
 * 2. 宿主容器已配置 RedissonClient Bean（@ConditionalOnBean，直接复用宿主连接池，不另建第二套 Redis 客户端）；
 * 3. sirius.wrench.dcc.enabled 不为 false（默认开启）。
 */
@AutoConfiguration
@ConditionalOnClass(RedissonClient.class)
@ConditionalOnBean(RedissonClient.class)
@ConditionalOnProperty(prefix = "sirius.wrench.dcc", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(DccProperties.class)
public class DccAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(DccAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean
    public DccConfigManager dccConfigManager(DccProperties properties, RedissonClient redissonClient) {
        return new DccConfigManager(properties, redissonClient);
    }

    @Bean(name = "dccConfigTopic")
    @ConditionalOnMissingBean(name = "dccConfigTopic")
    public RTopic dccConfigTopic(
            DccProperties properties,
            RedissonClient redissonClient,
            DccConfigManager dccConfigManager) {
        String topicName = properties.buildTopicName();
        RTopic topic = redissonClient.getTopic(topicName);
        topic.addListener(DccConfigMessage.class, (channel, message) -> {
            try {
                log.info("收到 DCC 广播消息 channel={} message={}", channel, message);
                dccConfigManager.adjustAttributeValue(message);
            } catch (Exception e) {
                log.error("处理 DCC 广播消息异常 channel={} message={}", channel, message, e);
            }
        });
        log.info("DCC 自动装配完成，已订阅 Redis 频道: {}", topicName);
        return topic;
    }

    @Bean
    @ConditionalOnMissingBean
    public DccConfigPublisher dccConfigPublisher(@Qualifier("dccConfigTopic") RTopic dccConfigTopic) {
        return new DccConfigPublisher(dccConfigTopic);
    }

    /**
     * 声明为 static @Bean：保证 BeanPostProcessor 注册时不会触发外部配置类的过早实例化。
     */
    @Bean
    @ConditionalOnMissingBean
    public static DccBeanPostProcessor dccBeanPostProcessor(
            ObjectProvider<DccConfigManager> dccConfigManagerProvider) {
        return new DccBeanPostProcessor(dccConfigManagerProvider);
    }
}
