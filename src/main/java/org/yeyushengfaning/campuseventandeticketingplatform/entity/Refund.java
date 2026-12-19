package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 退票退款实体，对应 {@code refunds} 表。
 * 记录已支付付费票申请退票后的模拟退款流水与处理状态。
 */
@Data
@TableName("refunds")
public class Refund {
    /** 退款记录主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 退款流水号（业务唯一） */
    private String refundNo;
    /** 关联订单 ID（对应 orders.id） */
    private Long orderId;
    /** 关联报名 ID（对应 registrations.id） */
    private Long registrationId;
    /** 申请退票的用户 ID（对应 users.id） */
    private Long userId;
    /** 退款金额 */
    private BigDecimal amount;
    /** 退票原因 */
    private String reason;
    /** 退款状态：SUCCESS 成功（当前为模拟退款，成功即记账） */
    private String status;
    /** 退款处理完成时间 */
    private LocalDateTime processedAt;
    /** 创建时间 */
    private LocalDateTime createdAt;
}
