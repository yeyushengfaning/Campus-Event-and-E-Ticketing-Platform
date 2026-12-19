package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 支付记录实体，对应 {@code payment_records} 表。
 * 保存模拟支付的流水信息，通过幂等键保证重复支付不会重复记账。
 */
@Data
@TableName("payment_records")
public class PaymentRecord {
    /** 支付记录主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 支付流水号（业务唯一） */
    private String paymentNo;
    /** 关联订单 ID（对应 orders.id） */
    private Long orderId;
    /** 支付幂等键（唯一，重复提交返回首次支付结果） */
    private String idempotencyKey;
    /** 支付金额 */
    private BigDecimal amount;
    /** 支付状态：SUCCESS 成功（当前为模拟支付，成功即记账） */
    private String status;
    /** 支付完成时间 */
    private LocalDateTime paidAt;
    /** 创建时间 */
    private LocalDateTime createdAt;
}
