package com.sirius.wrench.dcc.model;

import java.io.Serializable;

/**
 * 动态配置变更的 Redis Pub/Sub 结构化消息体。
 * <p>
 * 替代早期的 "key,value" 逗号拼接字符串协议，避免当配置值本身包含逗号
 * （如黑名单列表 "s01c01,s02c02"）时被错误截断。
 */
public class DccConfigMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 配置项名称（对应 @DCCValue 中冒号前的 key）。
     */
    private String attribute;

    /**
     * 更新后的配置值。
     */
    private String value;

    public DccConfigMessage() {
    }

    public DccConfigMessage(String attribute, String value) {
        this.attribute = attribute;
        this.value = value;
    }

    public String getAttribute() {
        return attribute;
    }

    public void setAttribute(String attribute) {
        this.attribute = attribute;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    @Override
    public String toString() {
        return "DccConfigMessage{attribute='" + attribute + "', value='" + value + "'}";
    }
}
