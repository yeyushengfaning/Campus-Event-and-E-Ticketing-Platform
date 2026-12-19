package org.yeyushengfaning.campuseventandeticketingplatform.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public final class AdminDtos {

    private AdminDtos() {
    }

    public record CreateUserRequest(
            @NotBlank(message = "用户名不能为空") @Size(min = 3, max = 30, message = "用户名长度为 3-30 位") String username,
            @NotBlank(message = "密码不能为空") @Size(min = 6, max = 64, message = "密码长度为 6-64 位") String password,
            @NotBlank(message = "角色不能为空") String role,
            @Size(max = 50, message = "昵称最长 50 位") String nickname,
            @Size(max = 100, message = "组织名称最长 100 位") String orgName,
            @Size(max = 100, message = "联系方式最长 100 位") String contact,
            @Size(max = 30, message = "学号最长 30 位") String studentNo,
            @Size(max = 20, message = "手机号最长 20 位") String phone,
            @Email(message = "邮箱格式不正确") @Size(max = 100) String email) {
    }

    public record UpdateRoleRequest(@NotBlank(message = "角色不能为空") String role) {
    }

    public record UpdateStatusRequest(@NotBlank(message = "状态不能为空") String status) {
    }

    public record ReviewRequest(
            @NotNull(message = "审核结果不能为空") Boolean approved,
            @Size(max = 500, message = "驳回原因最长 500 位") String reason) {
    }

    public record StaffAssignRequest(
            @NotNull(message = "核验员不能为空") Long verifierId,
            @NotNull(message = "场次不能为空") Long sessionId) {
    }

    public record StaffAssignmentView(
            Long id,
            Long verifierId,
            String verifierName,
            Long sessionId,
            Long eventId,
            String eventTitle,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String venueName) {
    }

    public record InventoryAuditView(
            Long id,
            Long ticketTypeId,
            String ticketTypeName,
            Long sessionId,
            String eventTitle,
            Integer oldTotalQuota,
            Integer newTotalQuota,
            String reason,
            Long operatorId,
            String operatorName,
            LocalDateTime createdAt) {
    }

    public record AdminOverviewView(
            long userCount,
            long participantCount,
            long organizerCount,
            long verifierCount,
            long eventCount,
            long publishedEventCount,
            long pendingReviewCount,
            long registrationCount,
            long checkedInCount) {
    }
}
