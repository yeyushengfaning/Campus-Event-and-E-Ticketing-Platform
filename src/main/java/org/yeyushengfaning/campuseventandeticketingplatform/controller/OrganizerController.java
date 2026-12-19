package org.yeyushengfaning.campuseventandeticketingplatform.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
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
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventDetailView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventListItem;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventStatsView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.NotifyRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.OrganizerRegistrationView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.SessionSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.SessionView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeUpdateRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeView;
import org.yeyushengfaning.campuseventandeticketingplatform.security.SecurityUtil;
import org.yeyushengfaning.campuseventandeticketingplatform.service.EventService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.ScheduleService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.StatisticsService;

import java.util.Map;

@Tag(name = "组织者端：活动、场次、票种、统计与导出")
@RestController
@RequestMapping("/api/organizer")
@PreAuthorize("hasRole('ORGANIZER')")
@RequiredArgsConstructor
public class OrganizerController {

    private final EventService eventService;
    private final ScheduleService scheduleService;
    private final StatisticsService statisticsService;

    // ------------------------------------------------------------------ 活动

    @Operation(summary = "本人活动列表（分页，可按审核状态与标题筛选）")
    @GetMapping("/events")
    public ApiResponse<PageResult<EventListItem>> myEvents(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(eventService.listOrganizerEvents(SecurityUtil.currentUserId(), status, keyword,
                EventController.safePage(page), EventController.safeSize(size)));
    }

    @Operation(summary = "创建活动（初始状态 PENDING_REVIEW，待运营审核）")
    @PostMapping("/events")
    public ApiResponse<EventDetailView> createEvent(@Valid @RequestBody EventSaveRequest req) {
        return ApiResponse.ok(eventService.createEvent(SecurityUtil.currentUserId(), req));
    }

    @Operation(summary = "本人活动详情（含场次、票种与剩余名额）")
    @GetMapping("/events/{id}")
    public ApiResponse<EventDetailView> eventDetail(@PathVariable Long id) {
        return ApiResponse.ok(eventService.getDetailForOrganizer(SecurityUtil.currentUserId(), id));
    }

    @Operation(summary = "修改本人活动（被驳回的活动修改后自动重新进入待审核并清空驳回原因）")
    @PutMapping("/events/{id}")
    public ApiResponse<EventDetailView> updateEvent(@PathVariable Long id,
                                                    @Valid @RequestBody EventSaveRequest req) {
        return ApiResponse.ok(eventService.updateEvent(SecurityUtil.currentUserId(), id, req));
    }

    @Operation(summary = "提交审核（需已配置至少一个场次和一个票种）")
    @PostMapping("/events/{id}/submit")
    public ApiResponse<EventDetailView> submitEvent(@PathVariable Long id) {
        return ApiResponse.ok(eventService.submitEvent(SecurityUtil.currentUserId(), id));
    }

    @Operation(summary = "下架本人已发布的活动并通知已报名用户")
    @PostMapping("/events/{id}/offline")
    public ApiResponse<EventDetailView> offlineEvent(@PathVariable Long id) {
        return ApiResponse.ok(eventService.offlineByOrganizer(SecurityUtil.currentUserId(), id));
    }

    @Operation(summary = "向已确认报名的用户发送活动变更通知")
    @PostMapping("/events/{id}/notify")
    public ApiResponse<Map<String, Integer>> notify(@PathVariable Long id,
                                                    @Valid @RequestBody NotifyRequest req) {
        int count = eventService.notifyParticipants(SecurityUtil.currentUserId(), id, req);
        return ApiResponse.ok(Map.of("notified", count));
    }

    // ------------------------------------------------------------------ 场次

    @Operation(summary = "为活动新增场次（校验时间合法性与场地冲突）")
    @PostMapping("/events/{eventId}/sessions")
    public ApiResponse<SessionView> createSession(@PathVariable Long eventId,
                                                  @Valid @RequestBody SessionSaveRequest req) {
        return ApiResponse.ok(scheduleService.createSession(SecurityUtil.currentUserId(), eventId, req));
    }

    @Operation(summary = "修改场次（已发布活动会通知已报名用户）")
    @PutMapping("/sessions/{sessionId}")
    public ApiResponse<SessionView> updateSession(@PathVariable Long sessionId,
                                                  @Valid @RequestBody SessionSaveRequest req) {
        return ApiResponse.ok(scheduleService.updateSession(SecurityUtil.currentUserId(), sessionId, req));
    }

    @Operation(summary = "删除场次（仅无报名记录时允许）")
    @DeleteMapping("/sessions/{sessionId}")
    public ApiResponse<Void> deleteSession(@PathVariable Long sessionId) {
        scheduleService.deleteSession(SecurityUtil.currentUserId(), sessionId);
        return ApiResponse.ok();
    }

    // ------------------------------------------------------------------ 票种

    @Operation(summary = "为场次新增票种（免费/付费、票价、总名额、每人限购）")
    @PostMapping("/sessions/{sessionId}/ticket-types")
    public ApiResponse<TicketTypeView> createTicketType(@PathVariable Long sessionId,
                                                        @Valid @RequestBody TicketTypeSaveRequest req) {
        return ApiResponse.ok(scheduleService.createTicketType(SecurityUtil.currentUserId(), sessionId, req));
    }

    @Operation(summary = "修改票种（调整总名额会留下审计记录，名额增加时通知候补者）")
    @PutMapping("/ticket-types/{ticketTypeId}")
    public ApiResponse<TicketTypeView> updateTicketType(@PathVariable Long ticketTypeId,
                                                        @Valid @RequestBody TicketTypeUpdateRequest req) {
        return ApiResponse.ok(scheduleService.updateTicketType(SecurityUtil.currentUserId(), ticketTypeId, req));
    }

    @Operation(summary = "删除票种（仅无报名/候补记录时允许）")
    @DeleteMapping("/ticket-types/{ticketTypeId}")
    public ApiResponse<Void> deleteTicketType(@PathVariable Long ticketTypeId) {
        scheduleService.deleteTicketType(SecurityUtil.currentUserId(), ticketTypeId);
        return ApiResponse.ok();
    }

    // ------------------------------------------------------------------ 名单 / 统计 / 导出

    @Operation(summary = "活动报名名单（分页，学号与手机号脱敏）")
    @GetMapping("/events/{id}/registrations")
    public ApiResponse<PageResult<OrganizerRegistrationView>> registrations(
            @PathVariable Long id,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(statisticsService.listRegistrations(SecurityUtil.currentUserId(), id, status, sessionId,
                EventController.safePage(page), EventController.safeSize(size)));
    }

    @Operation(summary = "导出活动报名/签到名单 CSV")
    @GetMapping("/events/{id}/registrations/export")
    public void export(@PathVariable Long id, HttpServletResponse response) {
        statisticsService.exportRegistrationsCsv(SecurityUtil.currentUserId(), id, response);
    }

    @Operation(summary = "活动统计（报名数、核验数、到场率、候补数、场次与票种分布）")
    @GetMapping("/events/{id}/stats")
    public ApiResponse<EventStatsView> stats(@PathVariable Long id) {
        return ApiResponse.ok(statisticsService.eventStats(SecurityUtil.currentUserId(), id));
    }

    @Operation(summary = "查看本人票种名额修改审计记录")
    @GetMapping("/audits")
    public ApiResponse<PageResult<org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.InventoryAuditView>> audits(
            @RequestParam(required = false) Long ticketTypeId,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(scheduleService.listAudits(ticketTypeId, EventController.safePage(page),
                EventController.safeSize(size)));
    }
}
