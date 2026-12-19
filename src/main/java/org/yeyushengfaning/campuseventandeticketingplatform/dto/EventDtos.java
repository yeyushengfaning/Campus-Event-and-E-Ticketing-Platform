package org.yeyushengfaning.campuseventandeticketingplatform.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class EventDtos {

    private EventDtos() {
    }

    public record EventSaveRequest(
            @NotBlank(message = "活动标题不能为空") @Size(max = 150, message = "活动标题最长 150 位") String title,
            @NotBlank(message = "活动分类不能为空") @Size(max = 50, message = "活动分类最长 50 位") String category,
            @Size(max = 255, message = "标签最长 255 位") String tags,
            @Size(max = 200, message = "地点最长 200 位") String location,
            @Size(max = 255, message = "封面地址过长") String coverUrl,
            @Size(max = 5000, message = "活动介绍最长 5000 位") String description,
            @Size(max = 5000, message = "参与须知最长 5000 位") String notice) {
    }

    public record SessionSaveRequest(
            @NotNull(message = "场地不能为空") Long venueId,
            @NotNull(message = "开始时间不能为空") LocalDateTime startTime,
            @NotNull(message = "结束时间不能为空") LocalDateTime endTime,
            @NotNull(message = "报名截止时间不能为空") LocalDateTime registrationDeadline) {
    }

    public record TicketTypeSaveRequest(
            @NotBlank(message = "票种名称不能为空") @Size(max = 100, message = "票种名称最长 100 位") String name,
            @NotBlank(message = "票种类型不能为空") String kind,
            @NotNull(message = "票价不能为空") @DecimalMin(value = "0", message = "票价不能为负数") BigDecimal price,
            @NotNull(message = "总名额不能为空") @Min(value = 1, message = "总名额至少为 1") Integer totalQuota,
            @NotNull(message = "每人限购数不能为空") @Min(value = 1, message = "每人限购数至少为 1") Integer maxPerUser) {
    }

    public record TicketTypeUpdateRequest(
            @Size(max = 100, message = "票种名称最长 100 位") String name,
            @DecimalMin(value = "0", message = "票价不能为负数") BigDecimal price,
            @Min(value = 1, message = "总名额至少为 1") Integer totalQuota,
            @Min(value = 1, message = "每人限购数至少为 1") Integer maxPerUser) {
    }

    public record NotifyRequest(
            @NotBlank(message = "通知标题不能为空") @Size(max = 150, message = "通知标题最长 150 位") String title,
            @NotBlank(message = "通知内容不能为空") @Size(max = 1000, message = "通知内容最长 1000 位") String content) {
    }

    public record VenueSaveRequest(
            @NotBlank(message = "场地名称不能为空") @Size(max = 100, message = "场地名称最长 100 位") String name,
            @Size(max = 200, message = "场地位置最长 200 位") String location,
            @NotNull(message = "容量不能为空") @Min(value = 1, message = "容量至少为 1") Integer capacity,
            @Size(max = 20) String status) {
    }

    public record VenueView(Long id, String name, String location, Integer capacity, String status) {
    }

    public record TicketTypeView(
            Long id,
            Long sessionId,
            String name,
            String kind,
            BigDecimal price,
            Integer totalQuota,
            Integer remainingQuota,
            Integer maxPerUser,
            String status) {
    }

    public record SessionView(
            Long id,
            Long eventId,
            Long venueId,
            String venueName,
            String venueLocation,
            Integer venueCapacity,
            LocalDateTime startTime,
            LocalDateTime endTime,
            LocalDateTime registrationDeadline,
            String status,
            List<TicketTypeView> ticketTypes) {
    }

    public record EventListItem(
            Long id,
            String title,
            String category,
            String tags,
            String location,
            Long organizerId,
            String organizerName,
            String organizerOrgName,
            String coverUrl,
            String description,
            String status,
            String rejectReason,
            LocalDateTime earliestStart,
            LocalDateTime latestEnd,
            BigDecimal minPrice,
            int totalQuota,
            int remainingQuota,
            int sessionCount,
            LocalDateTime createdAt) {
    }

    public record EventDetailView(
            Long id,
            String title,
            String category,
            String tags,
            String location,
            Long organizerId,
            String organizerName,
            String organizerOrgName,
            String organizerContact,
            String coverUrl,
            String description,
            String notice,
            String status,
            String rejectReason,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<SessionView> sessions) {
    }

    public record SessionStatsView(
            Long sessionId,
            Long venueId,
            String venueName,
            LocalDateTime startTime,
            LocalDateTime endTime,
            long confirmedCount,
            long checkedInCount) {
    }

    public record TicketTypeStatView(
            Long ticketTypeId,
            String ticketTypeName,
            String kind,
            long confirmedCount,
            int totalQuota,
            int remainingQuota) {
    }

    public record EventStatsView(
            Long eventId,
            String title,
            String status,
            long confirmedCount,
            long checkedInCount,
            double attendanceRate,
            long waitlistCount,
            int totalQuota,
            int remainingQuota,
            List<SessionStatsView> sessions,
            List<TicketTypeStatView> ticketTypes) {
    }

    public record TicketAvailability(
            Long eventId,
            String eventTitle,
            Long sessionId,
            String venueName,
            LocalDateTime startTime,
            LocalDateTime endTime,
            LocalDateTime registrationDeadline,
            Long ticketTypeId,
            String ticketTypeName,
            String kind,
            BigDecimal price,
            Integer totalQuota,
            Integer remainingQuota,
            Integer maxPerUser,
            boolean registrationOpen,
            boolean soldOut,
            boolean canWaitlist) {
    }

    public record OrganizerRegistrationView(
            Long id,
            String registrationNo,
            Long eventId,
            Long sessionId,
            LocalDateTime sessionStartTime,
            LocalDateTime sessionEndTime,
            String venueName,
            Long ticketTypeId,
            String ticketTypeName,
            Long userId,
            String nickname,
            String studentNoMasked,
            String phoneMasked,
            String status,
            String ticketNo,
            String ticketStatus,
            LocalDateTime checkedInAt,
            String orderNo,
            String orderStatus,
            BigDecimal orderAmount,
            LocalDateTime createdAt) {
    }
}
