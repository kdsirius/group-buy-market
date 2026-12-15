package com.sirius.wrench.ratelimiter.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 动态限流组件外部化配置属性。
 * <p>
 * 宿主服务可通过 {@code sirius.wrench.rate-limiter.*} 控制组件开关、本地令牌桶与黑名单缓存容量及过期窗口。
 */
@ConfigurationProperties(prefix = "sirius.wrench.rate-limiter")
public class RateLimiterProperties {

    /**
     * 是否启用动态限流自动装配（默认开启）。
     */
    private boolean enabled = true;

    /**
     * 动态限流开关默认值（open 开启限流 / close 关闭限流）。
     * 当宿主未启用 DCC 或 Redis 中尚无该开关配置时生效。
     */
    private String defaultSwitch = "open";

    /**
     * 单机令牌桶空闲过期时间（分钟，采用 expireAfterAccess，默认 1 分钟）。
     */
    private long limiterExpireMinutes = 1L;

    /**
     * 单机令牌桶缓存最大条目数（默认 10000，防止海量随机 Key 撑爆堆内存）。
     */
    private long limiterMaxSize = 10_000L;

    /**
     * 违规黑名单过期时间（小时，采用 expireAfterWrite，默认 24 小时）。
     */
    private long blacklistExpireHours = 24L;

    /**
     * 黑名单缓存最大条目数（默认 50000，防止 OOM）。
     */
    private long blacklistMaxSize = 50_000L;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getDefaultSwitch() {
        return defaultSwitch;
    }

    public void setDefaultSwitch(String defaultSwitch) {
        this.defaultSwitch = defaultSwitch;
    }

    public long getLimiterExpireMinutes() {
        return limiterExpireMinutes;
    }

    public void setLimiterExpireMinutes(long limiterExpireMinutes) {
        this.limiterExpireMinutes = limiterExpireMinutes;
    }

    public long getLimiterMaxSize() {
        return limiterMaxSize;
    }

    public void setLimiterMaxSize(long limiterMaxSize) {
        this.limiterMaxSize = limiterMaxSize;
    }

    public long getBlacklistExpireHours() {
        return blacklistExpireHours;
    }

    public void setBlacklistExpireHours(long blacklistExpireHours) {
        this.blacklistExpireHours = blacklistExpireHours;
    }

    public long getBlacklistMaxSize() {
        return blacklistMaxSize;
    }

    public void setBlacklistMaxSize(long blacklistMaxSize) {
        this.blacklistMaxSize = blacklistMaxSize;
    }
}
