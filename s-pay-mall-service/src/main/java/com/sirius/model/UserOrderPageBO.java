package com.sirius.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 用户订单游标分页内部业务结果 BO（服务层出参，与协议 DTO 隔离）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserOrderPageBO {

    /** 当前页订单明细 */
    private List<Order> orderList;

    /** 是否还有更多数据 */
    private boolean hasMore;

    /** 本页最后一条记录的主键 ID；空列表时为 null */
    private Long lastId;

}
