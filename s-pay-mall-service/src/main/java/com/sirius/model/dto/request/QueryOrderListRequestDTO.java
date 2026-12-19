package com.sirius.model.dto.request;

import lombok.Data;

/**
 * 查询用户订单列表请求 DTO（游标分页：按主键倒序向旧翻页）。
 */
@Data
public class QueryOrderListRequestDTO {

    /** 用户 ID */
    private String userId;

    /** 上一页最后一条记录的主键 ID；首次查询传 null */
    private Long lastId;

    /** 每页查询条数；不传默认 10，服务端上限 50 */
    private Integer pageSize;

}
