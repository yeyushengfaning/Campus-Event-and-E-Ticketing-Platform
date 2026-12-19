package org.yeyushengfaning.campuseventandeticketingplatform.dto;

import java.time.LocalDateTime;

public final class NotificationDtos {

    private NotificationDtos() {
    }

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

    public record UnreadCountView(long count) {
    }
}
