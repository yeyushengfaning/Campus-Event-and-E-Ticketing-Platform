package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 报名实体，对应 {@code registrations} 表。
 * 记录用户对某个场次某个票种的报名，贯穿待支付、已确认、候补、取消、过期与退票等状态。
 */
@Data
@TableName("registrations")
public class Registration {
    /** 报名主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 报名编号（业务唯一，用于展示与查询） */
    private String registrationNo;
    /** 报名用户 ID（对应 users.id） */
    private Long userId;
    /** 活动 ID（对应 events.id，冗余便于按活动查询） */
    private Long eventId;
    /** 场次 ID（对应 event_sessions.id） */
    private Long sessionId;
    /** 票种 ID（对应 ticket_types.id） */
    private Long ticketTypeId;
    /** 报名状态：PENDING_PAYMENT 待支付 / CONFIRMED 已确认 / CANCELLED 已取消 / WAITLISTED 候补中 / EXPIRED 已过期 / REFUNDED 已退票 */
    private String status;
    /** 关联订单 ID（对应 orders.id，付费票报名后写入） */
    private Long orderId;
    /** 报名幂等键（唯一，重复提交相同键返回同一条报名） */
    private String idempotencyKey;
    /** 取消时间（状态变为 CANCELLED / REFUNDED 时记录） */
    private LocalDateTime cancelledAt;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
