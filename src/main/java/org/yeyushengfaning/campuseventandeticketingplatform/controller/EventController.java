package org.yeyushengfaning.campuseventandeticketingplatform.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ApiResponse;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventDetailView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventListItem;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.VenueView;
import org.yeyushengfaning.campuseventandeticketingplatform.service.EventService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.ScheduleService;

import java.time.LocalDate;
import java.util.List;

@Tag(name = "活动发现（参与者）")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class EventController {

    private final EventService eventService;
    private final ScheduleService scheduleService;

    @Operation(summary = "分页检索已发布活动（关键词、分类、标签、日期范围）")
    @GetMapping("/events")
    public ApiResponse<PageResult<EventListItem>> listEvents(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(eventService.listPublished(keyword, category, tag, dateFrom, dateTo,
                safePage(page), safeSize(size)));
    }

    @Operation(summary = "已发布活动分类列表")
    @GetMapping("/events/categories")
    public ApiResponse<List<String>> categories() {
        return ApiResponse.ok(eventService.listPublishedCategories());
    }

    @Operation(summary = "活动详情（场次、场地、票种与实时剩余名额）")
    @GetMapping("/events/{id}")
    public ApiResponse<EventDetailView> detail(@PathVariable Long id) {
        return ApiResponse.ok(eventService.getPublishedDetail(id));
    }

    @Operation(summary = "场地列表（组织者排期使用，activeOnly=true 仅返回启用场地）")
    @GetMapping("/venues")
    public ApiResponse<List<VenueView>> venues(@RequestParam(defaultValue = "true") boolean activeOnly) {
        return ApiResponse.ok(scheduleService.listVenues(activeOnly));
    }

    static int safePage(Integer page) {
        return page == null || page < 1 ? 1 : page;
    }

    static int safeSize(Integer size) {
        if (size == null || size < 1) {
            return 10;
        }
        return Math.min(size, 100);
    }
}
