package com.sirius.config.dcc;

import com.sirius.common.Constants;
import com.sirius.wrench.dcc.annotation.DCCValue;
import org.springframework.stereotype.Service;

import java.util.Arrays;

/**
 * @author Sirius
 * @description 动态配置中心（底层自动装配由 common-wrench-starter 提供）
 * @date 2026年09月21日 12:17
 */
@Service
public class DCCService {

    /**
     * 降级开关：0 关闭降级，1 开启降级拦截。使用 volatile 保证 Redisson 监听线程热更新后对业务线程立即可见。
     */
    @DCCValue("downgradeSwitch:0")
    private volatile String downgradeSwitch;

    /**
     * 切量放行比例（0~100）。
     */
    @DCCValue("cutRange:100")
    private volatile String cutRange;

    /**
     * 来源渠道黑名单（多个组合以英文逗号分隔，如 s01c01,s02c02）。
     */
    @DCCValue("scBlacklist:s02c02")
    private volatile String scBlacklist;

    /**
     * 缓存开启开关：0 开启缓存，1 关闭缓存（降级直连 DB）。
     */
    @DCCValue("cacheOpenSwitch:0")
    private volatile String cacheOpenSwitch;

    public boolean isSCBlackIntercept(String source, String channel) {
        return Arrays.asList(scBlacklist.split(Constants.SPLIT)).contains(source + channel);
    }

    public boolean isDowngradeSwitch() {
        return "1".equals(downgradeSwitch);
    }

    public boolean isCutRange(String userId) {
        int hashCode = Math.abs(userId.hashCode());

        int lastTwoDigits = hashCode % 100;

        return lastTwoDigits <= Integer.parseInt(cutRange);
    }

    /**
     * 判断是否开启缓存：0 为开启，非 0（如 1）为关闭并降级直连数据库。
     */
    public boolean isCacheOpenSwitch() {
        return "0".equals(cacheOpenSwitch);
    }
}
