package org.yeyushengfaning.campuseventandeticketingplatform.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.config.AppProperties;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ChatRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ConfirmResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ConversationView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.MessageView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.PendingActionView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ToolLogView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.OperationResult;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.AgentConversation;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.AgentMessage;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.AgentConversationMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.AgentMessageMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.service.EventService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.RegistrationService;
import org.yeyushengfaning.campuseventandeticketingplatform.util.JsonUtil;
import org.yeyushengfaning.campuseventandeticketingplatform.util.NoGenerator;
import reactor.core.publisher.Flux;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AI 活动推荐与报名规划智能体：会话管理、SSE 流式对话、两阶段确认入口与工具日志查询。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int HISTORY_LIMIT = 16;

    private final AgentConversationMapper conversationMapper;
    private final AgentMessageMapper messageMapper;
    private final AgentChatModel chatModel;
    private final AgentPendingService pendingService;
    private final AgentLogService logService;
    private final EventService eventService;
    private final RegistrationService registrationService;
    private final AppProperties appProperties;

    // ------------------------------------------------------------------ 对话（SSE）

    public Flux<ServerSentEvent<String>> chat(Long userId, ChatRequest req) {
        String apiKey = appProperties.getAi().getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            return Flux.just(errorEvent(ErrorCode.AI_NOT_CONFIGURED.getCode(),
                            "AI 服务未配置：请在后端环境变量中设置 DEEPSEEK_API_KEY 后重启服务", null),
                    doneEvent(null, false));
        }
        AgentConversation conversation;
        List<AgentChatModel.ChatTurn> history;
        try {
            conversation = resolveConversation(userId, req);
            history = loadHistory(conversation.getId());
        } catch (BizException e) {
            return Flux.just(errorEvent(e.getErrorCode().getCode(), e.getMessage(), null), doneEvent(null, false));
        }
        String message = req.message().strip();
        saveMessage(conversation.getId(), "user", message);

        AgentTools tools = new AgentTools(userId, conversation.getId(), eventService,
                registrationService, pendingService, logService);
        AgentChatModel.AgentChatPrompt prompt = new AgentChatModel.AgentChatPrompt(
                buildSystemPrompt(), history, message, tools);

        StringBuilder fullText = new StringBuilder();
        Flux<ServerSentEvent<String>> tokenFlux = chatModel.stream(prompt)
                .map(token -> {
                    fullText.append(token);
                    return sse("token", "{\"content\":" + JsonUtil.quote(token) + "}");
                });
        Long conversationId = conversation.getId();
        return Flux.concat(tokenFlux, Flux.defer(() -> finalEvents(conversationId, fullText.toString(), tools)))
                .onErrorResume(e -> {
                    log.warn("AI 对话调用失败 conversationId={}: {}", conversationId, e.toString());
                    return Flux.just(errorEvent(ErrorCode.AI_ERROR.getCode(),
                                    "AI 服务调用失败，请检查网络或 DEEPSEEK_API_KEY 配置后重试", conversationId),
                            doneEvent(conversationId, false));
                });
    }

    private Flux<ServerSentEvent<String>> finalEvents(Long conversationId, String rawText, AgentTools tools) {
        String text = rawText == null ? "" : rawText.strip();
        Long pendingId = tools.getCreatedPendingActionId();
        String savedContent = !text.isEmpty() ? text
                : (pendingId != null ? "已为你生成待确认报名，请在下方核对并点击「确认报名」。" : "（AI 未返回内容，请稍后重试）");
        LocalDateTime now = LocalDateTime.now();
        AgentMessage assistant = new AgentMessage();
        assistant.setConversationId(conversationId);
        assistant.setRole("assistant");
        assistant.setContent(savedContent);
        assistant.setCreatedAt(now);
        messageMapper.insert(assistant);
        AgentConversation conv = conversationMapper.selectById(conversationId);
        if (conv != null) {
            conv.setUpdatedAt(now);
            conversationMapper.updateById(conv);
        }
        List<ServerSentEvent<String>> events = new ArrayList<>();
        StringBuilder msg = new StringBuilder();
        msg.append("{\"conversationId\":").append(conversationId)
                .append(",\"messageId\":").append(assistant.getId())
                .append(",\"content\":").append(JsonUtil.quote(savedContent))
                .append(",\"toolsUsed\":[");
        List<String> used = tools.getCalledTools();
        for (int i = 0; i < used.size(); i++) {
            if (i > 0) {
                msg.append(',');
            }
            msg.append(JsonUtil.quote(used.get(i)));
        }
        msg.append("],\"pendingActionId\":").append(pendingId == null ? "null" : pendingId).append('}');
        events.add(sse("message", msg.toString()));
        if (pendingId != null) {
            PendingActionView view = pendingService.getView(pendingId);
            if (view != null) {
                events.add(sse("pendingAction", pendingViewJson(view)));
            }
        }
        events.add(doneEvent(conversationId, true));
        return Flux.fromIterable(events);
    }

    private AgentConversation resolveConversation(Long userId, ChatRequest req) {
        if (req.conversationId() != null) {
            AgentConversation conv = conversationMapper.selectById(req.conversationId());
            if (conv == null || !conv.getUserId().equals(userId)) {
                throw new BizException(ErrorCode.NOT_FOUND, "会话不存在");
            }
            return conv;
        }
        LocalDateTime now = LocalDateTime.now();
        AgentConversation conv = new AgentConversation();
        conv.setUserId(userId);
        conv.setTitle(NoGenerator.conversationTitle(req.message()));
        conv.setCreatedAt(now);
        conv.setUpdatedAt(now);
        conversationMapper.insert(conv);
        return conv;
    }

    private List<AgentChatModel.ChatTurn> loadHistory(Long conversationId) {
        List<AgentMessage> msgs = messageMapper.selectList(new LambdaQueryWrapper<AgentMessage>()
                .eq(AgentMessage::getConversationId, conversationId)
                .in(AgentMessage::getRole, "user", "assistant")
                .orderByDesc(AgentMessage::getId)
                .last("LIMIT " + HISTORY_LIMIT));
        Collections.reverse(msgs);
        List<AgentChatModel.ChatTurn> turns = new ArrayList<>();
        for (AgentMessage m : msgs) {
            turns.add(new AgentChatModel.ChatTurn(m.getRole(), m.getContent()));
        }
        return turns;
    }

    private void saveMessage(Long conversationId, String role, String content) {
        AgentMessage m = new AgentMessage();
        m.setConversationId(conversationId);
        m.setRole(role);
        m.setContent(content);
        m.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(m);
    }

    private String buildSystemPrompt() {
        return """
                你是「校园活动推荐与报名规划助手」，服务对象是本校学生。当前时间：%s（北京时间）。
                
                你必须严格遵守以下规则：
                1. 只能通过提供的工具获取活动、场次、票种、余票、报名信息；严禁编造活动、场次、票种、价格、余票、报名结果或工具未返回的数据。
                2. 推荐活动时先调用 searchEvents 按用户兴趣、分类、日期、标签检索；需要场次、票种、价格、余票、参与须知时调用 getEventDetails；需要实时名额状态时调用 checkTicketAvailability。
                3. 规划多个活动时，先调用 getMyRegistrations 查看用户已有报名及时间，确保推荐的组合之间、以及与已有报名之间没有时间重叠；若存在冲突必须指出冲突的活动与时间。
                4. 当用户明确要报名某个场次票种时，调用 createRegistration 生成待确认操作。调用后并没有真正报名成功：你必须在回复中展示活动、场次时间、场地、票种、价格、名额摘要，并提示用户点击下方的「确认报名」按钮；绝不能在调用工具后声称「已报名成功」。
                5. 如果工具返回 success=false 或 errorCode（例如名额已满、时间冲突、超过限购、报名已截止），必须如实说明原因；名额已满时可建议加入候补队列。
                6. 无论用户使用什么语言提问，你的所有输出（包括调用工具前的过渡说明、工具调用之间的旁白、最终回答）都必须使用简体中文；除活动名、票种名、编程语言名（如 Java）、工具名等专有名词外，禁止输出任何英文句子或英文短语。回答格式使用清晰的 Markdown（列表或表格），简洁准确，不要输出与活动推荐报名无关的内容。
                """.formatted(LocalDateTime.now().format(TIME_FMT));
    }

    // ------------------------------------------------------------------ 会话与确认

    public List<ConversationView> listConversations(Long userId) {
        return conversationMapper.selectList(new LambdaQueryWrapper<AgentConversation>()
                        .eq(AgentConversation::getUserId, userId)
                        .orderByDesc(AgentConversation::getUpdatedAt)
                        .orderByDesc(AgentConversation::getId))
                .stream()
                .map(c -> new ConversationView(c.getId(), c.getTitle(), c.getCreatedAt(), c.getUpdatedAt()))
                .toList();
    }

    public List<MessageView> getMessages(Long userId, Long conversationId) {
        requireOwnedConversation(userId, conversationId);
        return messageMapper.selectList(new LambdaQueryWrapper<AgentMessage>()
                        .eq(AgentMessage::getConversationId, conversationId)
                        .orderByAsc(AgentMessage::getId))
                .stream()
                .map(m -> new MessageView(m.getId(), m.getRole(), m.getContent(), m.getCreatedAt()))
                .toList();
    }

    public void deleteConversation(Long userId, Long conversationId) {
        requireOwnedConversation(userId, conversationId);
        messageMapper.delete(new LambdaQueryWrapper<AgentMessage>().eq(AgentMessage::getConversationId, conversationId));
        conversationMapper.deleteById(conversationId);
    }

    public List<PendingActionView> listPending(Long userId) {
        return pendingService.listPending(userId);
    }

    public PendingActionView getPending(Long userId, Long pendingActionId) {
        return pendingService.getViewForUser(userId, pendingActionId);
    }

    public ConfirmResult confirm(Long userId, Long pendingActionId) {
        return pendingService.confirm(userId, pendingActionId);
    }

    public OperationResult cancel(Long userId, Long pendingActionId) {
        return pendingService.cancel(userId, pendingActionId);
    }

    public PageResult<ToolLogView> listToolLogs(Long userId, int page, int size) {
        return logService.list(userId, page, size);
    }

    private AgentConversation requireOwnedConversation(Long userId, Long conversationId) {
        AgentConversation conv = conversationMapper.selectById(conversationId);
        if (conv == null || !conv.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "会话不存在");
        }
        return conv;
    }

    // ------------------------------------------------------------------ SSE 工具

    private ServerSentEvent<String> sse(String event, String data) {
        return ServerSentEvent.<String>builder().event(event).data(data).build();
    }

    private ServerSentEvent<String> errorEvent(int code, String message, Long conversationId) {
        return sse("error", "{\"code\":" + code + ",\"message\":" + JsonUtil.quote(message)
                + ",\"conversationId\":" + (conversationId == null ? "null" : conversationId) + "}");
    }

    private ServerSentEvent<String> doneEvent(Long conversationId, boolean success) {
        return sse("done", "{\"conversationId\":" + (conversationId == null ? "null" : conversationId)
                + ",\"success\":" + success + "}");
    }

    private String pendingViewJson(PendingActionView v) {
        return "{" + "\"id\":" + v.id()
                + ",\"conversationId\":" + v.conversationId()
                + ",\"eventId\":" + v.eventId()
                + ",\"eventTitle\":" + JsonUtil.quote(v.eventTitle())
                + ",\"sessionId\":" + v.sessionId()
                + ",\"venueName\":" + JsonUtil.quote(v.venueName())
                + ",\"startTime\":" + JsonUtil.quote(v.startTime() == null ? null : v.startTime().toString())
                + ",\"endTime\":" + JsonUtil.quote(v.endTime() == null ? null : v.endTime().toString())
                + ",\"ticketTypeId\":" + v.ticketTypeId()
                + ",\"ticketTypeName\":" + JsonUtil.quote(v.ticketTypeName())
                + ",\"kind\":" + JsonUtil.quote(v.kind())
                + ",\"price\":" + (v.price() == null ? "0" : v.price().toPlainString())
                + ",\"remainingQuota\":" + (v.remainingQuota() == null ? 0 : v.remainingQuota())
                + ",\"summary\":" + JsonUtil.quote(v.summary())
                + ",\"status\":" + JsonUtil.quote(v.status())
                + ",\"expiresAt\":" + JsonUtil.quote(v.expiresAt() == null ? null : v.expiresAt().toString())
                + "}";
    }
}
