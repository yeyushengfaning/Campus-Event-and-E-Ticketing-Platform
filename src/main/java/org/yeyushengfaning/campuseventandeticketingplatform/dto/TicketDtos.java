package org.yeyushengfaning.campuseventandeticketingplatform.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class TicketDtos {

    private TicketDtos() {
    }

    public record RegisterRequest(
            @NotNull(message = "场次不能为空") Long sessionId,
            @NotNull(message = "票种不能为空") Long ticketTypeId,
            @Size(max = 100, message = "幂等键最长 100 位") String idempotencyKey) {
    }

    public record RegisterResult(
            Long registrationId,
            String registrationNo,
            String status,
            String ticketNo,
            String orderNo,
            String orderStatus,
            BigDecimal orderAmount,
            LocalDateTime orderExpireAt,
            String qrContent,
            String qrImageBase64,
            String message) {
    }

    public record PayRequest(@Size(max = 100, message = "幂等键最长 100 位") String idempotencyKey) {
    }

    public record PayResult(
            String orderNo,
            String status,
            String paymentNo,
            String ticketNo,
            String qrContent,
            String qrImageBase64,
            String message) {
    }

    public record CancelRequest(@Size(max = 255, message = "原因最长 255 位") String reason) {
    }

    public record RefundRequest(@Size(max = 255, message = "原因最长 255 位") String reason) {
    }

    public record WaitlistRequest(
            @NotNull(message = "场次不能为空") Long sessionId,
            @NotNull(message = "票种不能为空") Long ticketTypeId) {
    }

    public record WaitlistResult(
            Long waitlistId,
            Long registrationId,
            Long ticketTypeId,
            long position,
            String status,
            String message) {
    }

    public record RegistrationView(
            Long id,
            String registrationNo,
            Long eventId,
            String eventTitle,
            String eventCategory,
            String eventCoverUrl,
            Long sessionId,
            String venueName,
            String venueLocation,
            LocalDateTime startTime,
            LocalDateTime endTime,
            Long ticketTypeId,
            String ticketTypeName,
            String kind,
            BigDecimal price,
            String status,
            String orderNo,
            String orderStatus,
            BigDecimal orderAmount,
            LocalDateTime orderExpireAt,
            Long ticketId,
            String ticketNo,
            String ticketStatus,
            LocalDateTime checkedInAt,
            String qrContent,
            String qrImageBase64,
            Long waitlistId,
            boolean cancellable,
            boolean refundable,
            LocalDateTime createdAt) {
    }

    public record CheckinRequest(
            @NotNull(message = "场次不能为空") Long sessionId,
            @Size(max = 2000, message = "二维码内容过长") String qrContent,
            @Size(max = 40, message = "票号最长 40 位") String ticketNo,
            @Size(max = 255, message = "设备信息最长 255 位") String deviceInfo) {
    }

    public record CheckinResult(
            String result,
            String message,
            String ticketNo,
            Long ticketId,
            Long eventId,
            String eventTitle,
            Long sessionId,
            Long venueId,
            String venueName,
            LocalDateTime sessionStartTime,
            String ticketTypeName,
            String participantName,
            Long orderId,
            BigDecimal paidAmount,
            LocalDateTime checkedInAt,
            LocalDateTime firstCheckedInAt) {
    }

    public record VerifierSessionView(
            Long assignmentId,
            Long sessionId,
            Long eventId,
            String eventTitle,
            String eventCategory,
            Long venueId,
            String venueName,
            String venueLocation,
            LocalDateTime startTime,
            LocalDateTime endTime,
            long confirmedCount,
            long checkedInCount) {
    }

    public record OperationResult(String status, String message) {
    }

    public record RefundResult(
            String refundNo,
            String orderNo,
            BigDecimal amount,
            String status,
            String message) {
    }
}
