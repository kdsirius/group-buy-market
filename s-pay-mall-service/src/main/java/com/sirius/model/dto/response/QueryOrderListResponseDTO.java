package com.sirius.model.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/**
 * 查询用户订单列表响应 DTO。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QueryOrderListResponseDTO {

    /** 当前页订单列表（按 id 降序） */
    private List<OrderInfo> orderList;

    /** 是否还有更多历史订单 */
    private Boolean hasMore;

    /** 本页最后一条记录的主键 ID（下次翻页游标；空列表为 null） */
    private Long lastId;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderInfo {
        /** 订单表自增主键 ID */
        private Long id;
        /** 用户 ID */
        private String userId;
        /** 商品 ID */
        private String productId;
        /** 商品名称 */
        private String productName;
        /** 商城业务订单号 */
        private String orderId;
        /** 下单时间 */
        private Date orderTime;
        /** 订单原价金额 */
        private BigDecimal totalAmount;
        /** 订单状态码（见 OrderStatus） */
        private String status;
        /** 支付表单或模拟支付载荷 */
        private String payUrl;
        /** 营销类型：0无营销、1拼团 */
        private Integer marketType;
        /** 营销优惠金额 */
        private BigDecimal marketDeductionAmount;
        /** 实际支付金额 */
        private BigDecimal payAmount;
        /** 支付完成时间 */
        private Date payTime;
    }

}
