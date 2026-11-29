package com.sirius.common.sdk.weixin;

import com.thoughtworks.xstream.annotations.XStreamAlias;

/**
 * 微信文本消息的 XML 形态（协议实体，不是业务模型）。
 * 收到的消息所有字段都可能出现，统一收成一个类；
 * 字段名与微信协议的大小写完全一致（XStreamAlias 映射），缺一个就丢数据。
 */
@XStreamAlias("xml")
public class MessageTextEntity {
    /**
     * 开发者微信号（收发双方的身份，方向别搞反）
     */
    @XStreamAlias("ToUserName")
    private String toUserName;
    /**
     * 发送方帐号（一个 OpenID）
     */
    @XStreamAlias("FromUserName")
    private String fromUserName;
    /**
     * 消息创建时间（整型，协议里是秒级时间戳，此处按协议用字符串承载）
     */
    @XStreamAlias("CreateTime")
    private String createTime;
    /**
     * 消息类型：text/event/...
     */
    @XStreamAlias("MsgType")
    private String msgType;
    /**
     * 事件类型（msgType=event 时有值：SCAN/subscribe/...）
     */
    @XStreamAlias("Event")
    private String event;
    /**
     * 事件 KEY 值（扫码事件里是 scene_id 相关字符串）
     */
    @XStreamAlias("EventKey")
    private String eventKey;
    /**
     * 消息 id（64 位整型）
     */
    @XStreamAlias("MsgId")
    private String msgId;
    /**
     * 消息 id（微信新旧协议并存，两个字段都要接）
     */
    @XStreamAlias("MsgID")
    private String msgID;
    /**
     * 群发状态（本课程用不到，协议字段补全）
     */
    @XStreamAlias("Status")
    private String status;
    /**
     * 二维码 ticket（扫码事件里用它识别是哪张码）
     */
    @XStreamAlias("Ticket")
    private String ticket;
    /**
     * 文本内容（msgType=text 时有值）
     */
    @XStreamAlias("Content")
    private String content;

    public String getToUserName() {
        return toUserName;
    }

    public void setToUserName(String toUserName) {
        this.toUserName = toUserName;
    }

    public String getFromUserName() {
        return fromUserName;
    }

    public void setFromUserName(String fromUserName) {
        this.fromUserName = fromUserName;
    }

    public String getCreateTime() {
        return createTime;
    }

    public void setCreateTime(String createTime) {
        this.createTime = createTime;
    }

    public String getMsgType() {
        return msgType;
    }

    public void setMsgType(String msgType) {
        this.msgType = msgType;
    }

    public String getEvent() {
        return event;
    }

    public void setEvent(String event) {
        this.event = event;
    }

    public String getEventKey() {
        return eventKey;
    }

    public void setEventKey(String eventKey) {
        this.eventKey = eventKey;
    }

    public String getMsgId() {
        return msgId;
    }

    public void setMsgId(String msgId) {
        this.msgId = msgId;
    }

    public String getMsgID() {
        return msgID;
    }

    public void setMsgID(String msgID) {
        this.msgID = msgID;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getTicket() {
        return ticket;
    }

    public void setTicket(String ticket) {
        this.ticket = ticket;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }
}
