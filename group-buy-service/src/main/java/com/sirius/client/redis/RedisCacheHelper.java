package com.sirius.client.redis;

import com.sirius.config.dcc.DCCService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 函数式旁路缓存（Cache-Aside）辅助组件。
 * 统一封装“DCC 主动降级判断 → Redis 读取 → DB 回源（Supplier 延迟求值）→ 回写缓存 → Redis 异常被动降级”，
 * 通过组合方式按需注入仓储层，避免继承耦合与字段遮蔽。
 */
@Slf4j
@Component
public class RedisCacheHelper {

    @Resource
    private IRedisService redisService;

    @Resource
    private DCCService dccService;

    /**
     * 优先从缓存获取，未命中时回源数据库并写入缓存（不设过期时间）。
     *
     * @param cacheKey   缓存键
     * @param dbFallback 数据库回源查询函数（延迟求值，仅需查库时执行）
     * @param <T>        数据类型
     * @return 查询结果；数据库未查到时返回 null（不缓存空值）
     */
    public <T> T getFromCacheOrDb(String cacheKey, Supplier<T> dbFallback) {
        return getFromCacheOrDb(cacheKey, dbFallback, 0L, null);
    }

    /**
     * 优先从缓存获取，未命中时回源数据库并按指定 TTL 写入缓存。
     *
     * @param cacheKey   缓存键
     * @param dbFallback 数据库回源查询函数（延迟求值，仅需查库时执行）
     * @param expired    过期时长（<= 0 或 timeUnit 为 null 时写入无过期缓存）
     * @param timeUnit   过期时间单位
     * @param <T>        数据类型
     * @return 查询结果；数据库未查到时返回 null（不缓存空值）
     */
    public <T> T getFromCacheOrDb(String cacheKey, Supplier<T> dbFallback, long expired, TimeUnit timeUnit) {
        // 1. 主动降级：DCC 缓存开关关闭时直接回源数据库，不触碰 Redis
        if (!dccService.isCacheOpenSwitch()) {
            log.warn("缓存开关已关闭，主动降级直连数据库 cacheKey:{}", cacheKey);
            return dbFallback.get();
        }

        // 2. 尝试读取 Redis；若 Redis 超时、断连或反序列化异常，被动降级回源数据库
        try {
            T cacheResult = redisService.getValue(cacheKey);
            if (null != cacheResult) {
                return cacheResult;
            }
        } catch (Exception e) {
            log.warn("读取 Redis 缓存失败，自动降级回源数据库 cacheKey:{}", cacheKey, e);
        }

        // 3. 缓存未命中或读缓存异常，执行延迟回源查库（DB 自身异常不捕获，原样上抛）
        T dbResult = dbFallback.get();
        if (null == dbResult) {
            return null;
        }

        // 4. 回写缓存；写缓存失败仅告警，不影响返回已查到的数据库结果
        try {
            if (expired > 0 && timeUnit != null) {
                long expiredMillis = timeUnit.toMillis(expired);
                if (expiredMillis > 0) {
                    redisService.setValue(cacheKey, dbResult, expiredMillis);
                } else {
                    redisService.setValue(cacheKey, dbResult);
                }
            } else {
                redisService.setValue(cacheKey, dbResult);
            }
        } catch (Exception e) {
            log.warn("回写 Redis 缓存失败，忽略并直接返回数据库结果 cacheKey:{}", cacheKey, e);
        }

        return dbResult;
    }
}
