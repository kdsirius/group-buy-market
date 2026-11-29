package com.sirius.model.dto.request;

import lombok.Data;

/** 创建支付单；教学项目仍由请求传 userId，不宣称已做可信登录身份绑定。 */
@Data
public class CreatePayRequestDTO {
    /** 用户 ID（登录后获得） */
    private String userId;
    /** 商品编号 */
    private String productId;
    /** 空值表示开团。 */
    private String teamId;
    private Long activityId;
    /** 不传或0表示无营销，1表示拼团。 */
    private Integer marketType;
}
