package org.yeyushengfaning.campuseventandeticketingplatform.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ApiResponse;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.NotificationDtos.NotificationView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.NotificationDtos.UnreadCountView;
import org.yeyushengfaning.campuseventandeticketingplatform.security.SecurityUtil;
import org.yeyushengfaning.campuseventandeticketingplatform.service.NotificationService;

import java.util.Map;

@Tag(name = "站内消息通知")
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @Operation(summary = "我的消息列表（分页，可只看未读）")
    @GetMapping
    public ApiResponse<PageResult<NotificationView>> list(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(notificationService.list(SecurityUtil.currentUserId(), unreadOnly,
                EventController.safePage(page), EventController.safeSize(size)));
    }

    @Operation(summary = "未读消息数量")
    @GetMapping("/unread-count")
    public ApiResponse<UnreadCountView> unreadCount() {
        return ApiResponse.ok(new UnreadCountView(notificationService.unreadCount(SecurityUtil.currentUserId())));
    }

    @Operation(summary = "标记单条消息已读")
    @PostMapping("/{id}/read")
    public ApiResponse<Void> markRead(@PathVariable Long id) {
        notificationService.markRead(SecurityUtil.currentUserId(), id);
        return ApiResponse.ok();
    }

    @Operation(summary = "全部标记已读")
    @PostMapping("/read-all")
    public ApiResponse<Map<String, Integer>> markAllRead() {
        int updated = notificationService.markAllRead(SecurityUtil.currentUserId());
        return ApiResponse.ok(Map.of("updated", updated));
    }
}
