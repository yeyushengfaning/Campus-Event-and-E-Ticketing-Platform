package org.yeyushengfaning.campuseventandeticketingplatform.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.yeyushengfaning.campuseventandeticketingplatform.agent.AgentService;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ApiResponse;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ChatRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ConfirmResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ConversationView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.MessageView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.PendingActionView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ToolLogView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.OperationResult;
import org.yeyushengfaning.campuseventandeticketingplatform.security.SecurityUtil;
import reactor.core.publisher.Flux;

import java.util.List;

@Tag(name = "AI 活动推荐与报名规划智能体")
@RestController
@RequestMapping("/api/agent")
@RequiredArgsConstructor
public class AgentController {

    private final AgentService agentService;

    @Operation(summary = "流式对话（SSE：token / message / pendingAction / error / done 事件）")
    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> chat(@Valid @RequestBody ChatRequest req) {
        return agentService.chat(SecurityUtil.currentUserId(), req);
    }

    @Operation(summary = "我的会话列表")
    @GetMapping("/conversations")
    public ApiResponse<List<ConversationView>> conversations() {
        return ApiResponse.ok(agentService.listConversations(SecurityUtil.currentUserId()));
    }

    @Operation(summary = "某个会话的消息记录")
    @GetMapping("/conversations/{id}/messages")
    public ApiResponse<List<MessageView>> messages(@PathVariable Long id) {
        return ApiResponse.ok(agentService.getMessages(SecurityUtil.currentUserId(), id));
    }

    @Operation(summary = "删除会话")
    @DeleteMapping("/conversations/{id}")
    public ApiResponse<Void> deleteConversation(@PathVariable Long id) {
        agentService.deleteConversation(SecurityUtil.currentUserId(), id);
        return ApiResponse.ok();
    }

    @Operation(summary = "我当前未过期的待确认报名操作列表")
    @GetMapping("/pending-actions")
    public ApiResponse<List<PendingActionView>> pendingActions() {
        return ApiResponse.ok(agentService.listPending(SecurityUtil.currentUserId()));
    }

    @Operation(summary = "查看单个待确认报名操作")
    @GetMapping("/pending-actions/{id}")
    public ApiResponse<PendingActionView> pendingAction(@PathVariable Long id) {
        return ApiResponse.ok(agentService.getPending(SecurityUtil.currentUserId(), id));
    }

    @Operation(summary = "确认待确认报名（幂等；后端二次校验名额并执行真实报名）")
    @PostMapping("/confirmations/{id}/confirm")
    public ApiResponse<ConfirmResult> confirm(@PathVariable Long id) {
        return ApiResponse.ok(agentService.confirm(SecurityUtil.currentUserId(), id));
    }

    @Operation(summary = "取消待确认报名")
    @PostMapping("/confirmations/{id}/cancel")
    public ApiResponse<OperationResult> cancel(@PathVariable Long id) {
        return ApiResponse.ok(agentService.cancel(SecurityUtil.currentUserId(), id));
    }

    @Operation(summary = "我的智能体工具调用日志")
    @GetMapping("/tool-logs")
    public ApiResponse<PageResult<ToolLogView>> toolLogs(
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(agentService.listToolLogs(SecurityUtil.currentUserId(),
                EventController.safePage(page), EventController.safeSize(size)));
    }
}
