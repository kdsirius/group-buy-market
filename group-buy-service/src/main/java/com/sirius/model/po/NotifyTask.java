package com.sirius.model.po;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * @author Sirius
 * @description 通知回调任务
 * @date 2026年09月25日 15:15
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class NotifyTask {

    /** 自增ID */
    private Long id;
    /** 活动ID */
    private Long activityId;
    /** 拼单组队ID */
    private String teamId;
    /** 回调种类 */
    private String notifyCategory;
    /** 回调类型：HTTP、MQ。 */
    private String notifyType;
    /** MQ 路由键。 */
    private String notifyMQ;
    /** HTTP 回调地址。 */
    private String notifyUrl;
    /** 回调次数 */
    private Integer notifyCount;
    /** 回调状态【0初始、1完成、2重试、3失败】 */
    private Integer notifyStatus;
    /** 参数对象 */
    private String parameterJson;
    /** 唯一标识（用于一团多任务防重与精准定位） */
    private String uuid;
    /** 创建时间 */
    private Date createTime;
    /** 更新时间 */
    private Date updateTime;

}
