package com.sirius.wrench.dcc.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 动态配置中心（DCC）外部化配置属性。
 * <p>
 * 宿主服务只需在 application.yml 中配置 {@code sirius.wrench.dcc.system}，
 * 即可在共用同一个 Redis 实例时实现多服务的配置 Key 与 Pub/Sub 频道天然隔离。
 */
@ConfigurationProperties(prefix = "sirius.wrench.dcc")
public class DccProperties {

    private static final String KEY_INFIX = "_dcc_";
    private static final String TOPIC_PREFIX = "SIRIUS_WRENCH_DCC_TOPIC_";

    /**
     * 是否启用动态配置中心自动装配（默认开启）。
     */
    private boolean enabled = true;

    /**
     * 当前业务系统命名空间标识（如 group-buy-market），用于拼接 Redis Key 与订阅频道。
     */
    private String system = "default";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getSystem() {
        return system;
    }

    public void setSystem(String system) {
        this.system = system;
    }

    /**
     * 拼装配置项对应的 Redis Key，例如：group-buy-market_dcc_downgradeSwitch。
     */
    public String buildConfigKey(String attribute) {
        return resolveSystem() + KEY_INFIX + attribute;
    }

    /**
     * 拼装动态配置变更广播所使用的 Redis Pub/Sub 频道名。
     */
    public String buildTopicName() {
        return TOPIC_PREFIX + resolveSystem();
    }

    private String resolveSystem() {
        if (system == null || system.trim().isEmpty()) {
            return "default";
        }
        return system.trim();
    }
}
