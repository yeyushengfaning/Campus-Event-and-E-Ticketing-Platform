package org.yeyushengfaning.campuseventandeticketingplatform.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * 运营管理后台相关的请求与视图 DTO。
 */
public final class AdminDtos {

    private AdminDtos() {
    }

    /**
     * 创建后台账号请求（组织者 / 核验员 / 管理员）。
     *
     * @param username  登录用户名，3-30 位，全局唯一
     * @param password  初始密码，6-64 位，服务端加密存储
     * @param role      角色：ORGANIZER 组织者 / VERIFIER 核验员 / ADMIN 运营管理员
     * @param nickname  昵称，可选
     * @param orgName   组织 / 社团名称，仅 ORGANIZER 使用，写入组织者资料
     * @param contact   联系方式，仅 ORGANIZER 使用，写入组织者资料
     * @param studentNo 学号，可选，非空时全局唯一
     * @param phone     手机号，可选
     * @param email     邮箱，可选
     */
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

    /**
     * 调整用户角色请求。
     *
     * @param role 目标角色：PARTICIPANT 参与者 / ORGANIZER 组织者 / VERIFIER 核验员 / ADMIN 运营管理员
     */
    public record UpdateRoleRequest(@NotBlank(message = "角色不能为空") String role) {
    }

    /**
     * 启用 / 禁用用户请求。
     *
     * @param status 目标状态：ACTIVE 正常 / DISABLED 禁用
     */
    public record UpdateStatusRequest(@NotBlank(message = "状态不能为空") String status) {
    }

    /**
     * 活动审核请求。
     *
     * @param approved 是否通过：true 通过并发布为 PUBLISHED / false 驳回为 REJECTED
     * @param reason   驳回原因，驳回时必填，最长 500 位
     */
    public record ReviewRequest(
            @NotNull(message = "审核结果不能为空") Boolean approved,
            @Size(max = 500, message = "驳回原因最长 500 位") String reason) {
    }

    /**
     * 核验员场次分配请求。
     *
     * @param verifierId 核验员用户 ID
     * @param sessionId  被分配的场次 ID，重复分配返回 409
     */
    public record StaffAssignRequest(
            @NotNull(message = "核验员不能为空") Long verifierId,
            @NotNull(message = "场次不能为空") Long sessionId) {
    }

    /**
     * 核验员场次分配记录视图。
     *
     * @param id           分配记录 ID
     * @param verifierId   核验员用户 ID
     * @param verifierName 核验员昵称
     * @param sessionId    场次 ID
     * @param eventId      场次所属活动 ID
     * @param eventTitle   活动标题
     * @param startTime    场次开始时间
     * @param endTime      场次结束时间
     * @param venueName    场地名称
     */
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

    /**
     * 票种名额调整审计记录视图。
     *
     * @param id             审计记录 ID
     * @param ticketTypeId   票种 ID
     * @param ticketTypeName 票种名称
     * @param sessionId      票种所属场次 ID
     * @param eventTitle     场次所属活动标题
     * @param oldTotalQuota  调整前总名额
     * @param newTotalQuota  调整后总名额
     * @param reason         调整原因
     * @param operatorId     操作人用户 ID
     * @param operatorName   操作人昵称
     * @param createdAt      调整时间
     */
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

    /**
     * 运营后台数据总览视图。
     *
     * @param userCount           用户总数
     * @param participantCount    参与者人数
     * @param organizerCount      组织者人数
     * @param verifierCount       核验员人数
     * @param eventCount          活动总数
     * @param publishedEventCount 已发布活动数
     * @param pendingReviewCount  待审核活动数
     * @param registrationCount   报名总数
     * @param checkedInCount      已核验总数
     */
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
