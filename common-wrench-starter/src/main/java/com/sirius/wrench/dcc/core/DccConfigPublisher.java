package com.sirius.wrench.dcc.core;

import com.sirius.wrench.dcc.model.DccConfigMessage;
import org.redisson.api.RTopic;

/**
 * 动态配置变更统一发布器。
 * <p>
 * 屏蔽底层 Redis Topic Bean 名称与频道拼装细节，业务侧 Controller 只需注入本类并调用 {@link #publish(String, String)}。
 */
public class DccConfigPublisher {

    private final RTopic dccConfigTopic;

    public DccConfigPublisher(RTopic dccConfigTopic) {
        this.dccConfigTopic = dccConfigTopic;
    }

    /**
     * 向当前系统命名空间下的所有应用实例广播配置变更事件。
     *
     * @param attribute 配置项名称（对应 @DCCValue 冒号前的 key）
     * @param value     最新配置值（允许包含逗号、冒号等任意字符）
     * @return 接收到消息的订阅客户端数量
     */
    public long publish(String attribute, String value) {
        if (attribute == null || attribute.trim().isEmpty()) {
            throw new IllegalArgumentException("DCC 配置键不能为空");
        }
        if (value == null) {
            throw new IllegalArgumentException("DCC 配置值不能为 null");
        }
        return dccConfigTopic.publish(new DccConfigMessage(attribute.trim(), value));
    }
}
