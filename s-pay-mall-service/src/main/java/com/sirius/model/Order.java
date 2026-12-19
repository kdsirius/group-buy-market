package com.sirius.model;

import com.sirius.model.enums.OrderStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Date;

/** 订单实体：有业务订单号，状态会随支付流程变化。 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Order {
    /** 订单表自增主键，用于游标分页 */
    private Long id;
    private String productId;
    private String productName;
    private String orderId;
    private Date orderTime;
    private BigDecimal totalAmount;
    private OrderStatus orderStatus;
    private String payUrl;
    /** 支付完成时间 */
    private Date payTime;

    /** 创建订单时就保存选择，恢复 CREATE 时不能被新请求改成原价单。 */
    private Integer marketType;
    /** 金额随支付信息写入，CREATE 中可能尚未取得快照。 */
    private BigDecimal marketDeductionAmount;
    private BigDecimal payAmount;
    /** 支付后从本地订单读取用户，不使用回调外部传入的任意用户。 */
    private String userId;
}
