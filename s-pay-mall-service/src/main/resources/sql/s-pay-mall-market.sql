CREATE DATABASE IF NOT EXISTS `s-pay-mall-market` DEFAULT CHARACTER SET utf8mb4;
USE `s-pay-mall-market`;

DROP TABLE IF EXISTS `pay_order`;

CREATE TABLE `pay_order` (
    `id` int unsigned NOT NULL AUTO_INCREMENT COMMENT '自增ID',
    `user_id` varchar(32) NOT NULL COMMENT '用户ID',
    `product_id` varchar(16) NOT NULL COMMENT '商品ID',
    `product_name` varchar(64) NOT NULL COMMENT '商品名称快照',
    `order_id` varchar(16) NOT NULL COMMENT '业务订单号',
    `order_time` datetime NOT NULL COMMENT '下单时间',
    `total_amount` decimal(8,2) unsigned DEFAULT NULL COMMENT '订单金额快照',
    `status` varchar(32) NOT NULL COMMENT '订单状态: CREATE-创建完成, PAY_WAIT-等待支付,PAY_SUCCESS-支付成功,DEAL_DONE-交易完成,CLOSE-超时关单',
    `pay_url` varchar(2014) DEFAULT NULL COMMENT '支付表单，3-5 写入',
    `pay_time` datetime DEFAULT NULL COMMENT '支付时间',
    `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_order_id` (`order_id`),
    KEY `idx_user_id_product_id` (`user_id`, `product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;