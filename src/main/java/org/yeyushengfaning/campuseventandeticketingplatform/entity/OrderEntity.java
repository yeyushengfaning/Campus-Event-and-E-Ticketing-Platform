package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单实体，对应 {@code orders} 表。
 * 付费票报名后生成待支付订单并锁定名额，支付成功后出票，超时未支付自动取消并回补名额。
 */
@Data
@TableName("orders")
public class OrderEntity {
    /** 订单主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 订单号（业务唯一，用于支付与展示） */
    private String orderNo;
    /** 下单用户 ID（对应 users.id） */
    private Long userId;
    /** 关联报名 ID（对应 registrations.id，一笔报名最多一个订单） */
    private Long registrationId;
    /** 票种 ID（对应 ticket_types.id） */
    private Long ticketTypeId;
    /** 订单金额 */
    private BigDecimal amount;
    /** 订单状态：PENDING_PAYMENT 待支付 / PAID 已支付 / CANCELLED 已取消 / REFUNDED 已退款 */
    private String status;
    /** 支付截止时间（创建后默认 15 分钟有效） */
    private LocalDateTime expireAt;
    /** 支付完成时间（状态变为 PAID 时写入） */
    private LocalDateTime paidAt;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
