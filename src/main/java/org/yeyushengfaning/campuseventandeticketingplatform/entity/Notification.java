package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 站内通知实体，对应 {@code notifications} 表。
 * 报名、支付、退票、候补、审核与活动变更等事件都会向相关用户写入通知。
 */
@Data
@TableName("notifications")
public class Notification {
    /** 通知主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 接收通知的用户 ID（对应 users.id） */
    private Long userId;
    /** 通知类型：REGISTRATION_SUCCESS 报名成功 / REGISTRATION_CANCELLED 报名取消 / WAITLIST_JOINED 候补加入 / WAITLIST_AVAILABLE 候补名额释放 / PAYMENT_SUCCESS 支付成功 / REFUND_SUCCESS 退票成功 / EVENT_CHANGED 活动变更 / EVENT_REMINDER 活动提醒 */
    private String type;
    /** 通知标题 */
    private String title;
    /** 通知正文内容 */
    private String content;
    /** 关联业务 ID（如活动 ID、报名 ID 等，便于前端跳转定位） */
    private Long bizId;
    /** 是否已读：0 未读 / 1 已读 */
    private Integer isRead;
    /** 已读时间（标记已读时写入） */
    private LocalDateTime readAt;
    /** 通知发送时间 */
    private LocalDateTime createdAt;
}
