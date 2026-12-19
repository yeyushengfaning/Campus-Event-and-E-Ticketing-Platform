package org.yeyushengfaning.campuseventandeticketingplatform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class AgentDtos {

    private AgentDtos() {
    }

    public record ChatRequest(
            Long conversationId,
            @NotBlank(message = "消息内容不能为空") @Size(max = 2000, message = "消息最长 2000 位") String message) {
    }

    public record ConversationView(
            Long id,
            String title,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    public record MessageView(
            Long id,
            String role,
            String content,
            LocalDateTime createdAt) {
    }

    public record PendingActionView(
            Long id,
            Long conversationId,
            Long eventId,
            String eventTitle,
            Long sessionId,
            String venueName,
            LocalDateTime startTime,
            LocalDateTime endTime,
            Long ticketTypeId,
            String ticketTypeName,
            String kind,
            BigDecimal price,
            Integer remainingQuota,
            String summary,
            String status,
            LocalDateTime expiresAt) {
    }

    public record ToolLogView(
            Long id,
            Long conversationId,
            String toolName,
            String argumentsSummary,
            String resultSummary,
            boolean success,
            long durationMs,
            LocalDateTime createdAt) {
    }

    public record ConfirmResult(
            Long pendingActionId,
            String status,
            Long registrationId,
            String registrationNo,
            String registrationStatus,
            String ticketNo,
            String orderNo,
            String orderStatus,
            BigDecimal orderAmount,
            LocalDateTime orderExpireAt,
            String qrContent,
            String qrImageBase64,
            String message) {
    }
}
