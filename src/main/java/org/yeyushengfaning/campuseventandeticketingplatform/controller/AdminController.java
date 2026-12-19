package org.yeyushengfaning.campuseventandeticketingplatform.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ApiResponse;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.AdminOverviewView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.CreateUserRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.InventoryAuditView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.ReviewRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.StaffAssignRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.StaffAssignmentView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.UpdateRoleRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.UpdateStatusRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AuthDtos.UserView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventDetailView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventListItem;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.VenueSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.VenueView;
import org.yeyushengfaning.campuseventandeticketingplatform.security.SecurityUtil;
import org.yeyushengfaning.campuseventandeticketingplatform.service.EventService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.ScheduleService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.StatisticsService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.UserAdminService;

@Tag(name = "运营后台：审核、用户角色、核验分配、名额审计")
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminController {

    private final EventService eventService;
    private final ScheduleService scheduleService;
    private final StatisticsService statisticsService;
    private final UserAdminService userAdminService;

    @Operation(summary = "平台数据总览")
    @GetMapping("/overview")
    public ApiResponse<AdminOverviewView> overview() {
        return ApiResponse.ok(statisticsService.adminOverview());
    }

    // ------------------------------------------------------------------ 活动审核

    @Operation(summary = "全部活动列表（分页，可按状态与标题筛选）")
    @GetMapping("/events")
    public ApiResponse<PageResult<EventListItem>> events(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(eventService.listAllForAdmin(status, keyword,
                EventController.safePage(page), EventController.safeSize(size)));
    }

    @Operation(summary = "活动详情（运营视角，可查看任意状态）")
    @GetMapping("/events/{id}")
    public ApiResponse<EventDetailView> eventDetail(@PathVariable Long id) {
        return ApiResponse.ok(eventService.getDetailForAdmin(id));
    }

    @Operation(summary = "审核活动（通过则发布并通知组织者；驳回必须填写原因）")
    @PostMapping("/events/{id}/review")
    public ApiResponse<EventDetailView> review(@PathVariable Long id, @Valid @RequestBody ReviewRequest req) {
        return ApiResponse.ok(eventService.review(SecurityUtil.currentUserId(), id, req));
    }

    @Operation(summary = "下架违规活动并通知已报名用户与组织者")
    @PostMapping("/events/{id}/offline")
    public ApiResponse<EventDetailView> offline(@PathVariable Long id) {
        return ApiResponse.ok(eventService.offlineByAdmin(id));
    }

    // ------------------------------------------------------------------ 用户与角色

    @Operation(summary = "用户列表（分页，可按角色与关键词筛选）")
    @GetMapping("/users")
    public ApiResponse<PageResult<UserView>> users(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(userAdminService.listUsers(role, keyword,
                EventController.safePage(page), EventController.safeSize(size)));
    }

    @Operation(summary = "创建组织者/核验员/运营账号")
    @PostMapping("/users")
    public ApiResponse<UserView> createUser(@Valid @RequestBody CreateUserRequest req) {
        return ApiResponse.ok(userAdminService.createUser(req));
    }

    @Operation(summary = "修改用户角色")
    @PutMapping("/users/{id}/role")
    public ApiResponse<UserView> updateRole(@PathVariable Long id, @Valid @RequestBody UpdateRoleRequest req) {
        return ApiResponse.ok(userAdminService.updateRole(SecurityUtil.currentUserId(), id, req.role()));
    }

    @Operation(summary = "启用/禁用用户")
    @PutMapping("/users/{id}/status")
    public ApiResponse<UserView> updateStatus(@PathVariable Long id, @Valid @RequestBody UpdateStatusRequest req) {
        return ApiResponse.ok(userAdminService.updateStatus(SecurityUtil.currentUserId(), id, req.status()));
    }

    // ------------------------------------------------------------------ 核验员分配

    @Operation(summary = "核验员场次分配列表")
    @GetMapping("/staff-assignments")
    public ApiResponse<PageResult<StaffAssignmentView>> assignments(
            @RequestParam(required = false) Long verifierId,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(userAdminService.listAssignments(verifierId,
                EventController.safePage(page), EventController.safeSize(size)));
    }

    @Operation(summary = "将场次分配给核验员")
    @PostMapping("/staff-assignments")
    public ApiResponse<StaffAssignmentView> assign(@Valid @RequestBody StaffAssignRequest req) {
        return ApiResponse.ok(userAdminService.assignStaff(SecurityUtil.currentUserId(), req));
    }

    @Operation(summary = "取消核验员场次分配")
    @DeleteMapping("/staff-assignments/{id}")
    public ApiResponse<Void> removeAssignment(@PathVariable Long id) {
        userAdminService.removeAssignment(id);
        return ApiResponse.ok();
    }

    // ------------------------------------------------------------------ 审计 / 场地

    @Operation(summary = "票种名额修改审计记录（全部）")
    @GetMapping("/audits")
    public ApiResponse<PageResult<InventoryAuditView>> audits(
            @RequestParam(required = false) Long ticketTypeId,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(scheduleService.listAudits(ticketTypeId,
                EventController.safePage(page), EventController.safeSize(size)));
    }

    @Operation(summary = "场地列表（含停用场地）")
    @GetMapping("/venues")
    public ApiResponse<java.util.List<VenueView>> venues() {
        return ApiResponse.ok(scheduleService.listVenues(false));
    }

    @Operation(summary = "新增场地")
    @PostMapping("/venues")
    public ApiResponse<VenueView> createVenue(@Valid @RequestBody VenueSaveRequest req) {
        return ApiResponse.ok(scheduleService.createVenue(req));
    }

    @Operation(summary = "修改场地")
    @PutMapping("/venues/{id}")
    public ApiResponse<VenueView> updateVenue(@PathVariable Long id, @Valid @RequestBody VenueSaveRequest req) {
        return ApiResponse.ok(scheduleService.updateVenue(id, req));
    }
}
