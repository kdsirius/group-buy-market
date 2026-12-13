package com.sirius.config.dcc;

import com.sirius.common.annotations.DCCValue;
import com.sirius.common.Constants;
import org.springframework.stereotype.Service;

import java.util.Arrays;

/**
 * @author Sirius
 * @description 动态配置中心
 * @date 2026年09月21日 12:17
 */
@Service
public class DCCService {

    @DCCValue("downgradeSwitch:0")
    private String downgradeSwitch;

    @DCCValue("cutRange:100")
    private String cutRange;

    @DCCValue("scBlacklist:s02c02")
    private String scBlacklist;

    /**
     * 缓存开启开关：0 开启缓存，1 关闭缓存（降级直连 DB）。
     * 注意：@DCCValue 的 key 必须与字段名完全一致，否则 DCCValueBeanFactory 运行时反射赋值会抛 NoSuchFieldException。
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
