package org.yeyushengfaning.campuseventandeticketingplatform.dto;

import java.time.LocalDateTime;

/**
 * 站内通知相关的视图 DTO。
 */
public final class NotificationDtos {

    private NotificationDtos() {
    }

    /**
     * 通知列表项视图。
     *
     * @param id        通知 ID
     * @param type      通知类型：REGISTRATION_SUCCESS 报名成功 / REGISTRATION_CANCELLED 报名取消 / WAITLIST_JOINED 加入候补 / WAITLIST_AVAILABLE 候补名额释放 / PAYMENT_SUCCESS 支付成功 / REFUND_SUCCESS 退票成功 / EVENT_CHANGED 活动变更 / EVENT_REMINDER 活动提醒
     * @param title     通知标题
     * @param content   通知正文
     * @param bizId     关联业务 ID（如活动或报名 ID，便于前端跳转）
     * @param read      是否已读
     * @param readAt    已读时间，未读时为 null
     * @param createdAt 通知发送时间
     */
    public record NotificationView(
            Long id,
            String type,
            String title,
            String content,
            Long bizId,
            boolean read,
            LocalDateTime readAt,
            LocalDateTime createdAt) {
    }

    /**
     * 未读通知数量视图。
     *
     * @param count 当前用户的未读通知条数
     */
    public record UnreadCountView(long count) {
    }
}
