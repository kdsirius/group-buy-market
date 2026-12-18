package com.sirius.model.bo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;

/**
 * 拼团交易通知任务快照（成团结算或逆向退单）；支持一团多任务，通过 uuid 唯一标识与加锁。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotifyTaskBO {
    private String teamId;
    /** 回调业务种类（见 TaskNotifyCategory）。 */
    private String notifyCategory;
    private String notifyType;
    private String notifyMQ;
    private String notifyUrl;
    /** 已尝试次数；本次发送前读取这个数。 */
    private Integer notifyCount;
    /** 通知消息 JSON，不在发送端重新查询订单。 */
    private String parameterJson;
    /** 任务全局唯一标识，避免同团多笔退单通知互相覆盖。 */
    private String uuid;

    public String lockKey() {
        String keySuffix = StringUtils.isNotBlank(uuid) ? uuid : teamId;
        return "notify_job_lock_key_" + keySuffix;
    }
}
