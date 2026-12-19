package org.yeyushengfaning.campuseventandeticketingplatform.agent;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.PendingActionView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventDetailView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventListItem;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.SessionView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketAvailability;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegistrationView;
import org.yeyushengfaning.campuseventandeticketingplatform.service.EventService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.RegistrationService;
import org.yeyushengfaning.campuseventandeticketingplatform.util.JsonUtil;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * AI 智能体可调用的受控业务工具集合（每次对话请求创建一个实例，绑定当前登录用户和会话）。
 * 所有工具只通过 Service 层访问业务数据，userId 来自安全上下文，绝不接受模型传入的 userId。
 */
public class AgentTools {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final Long userId;
    private final Long conversationId;
    private final EventService eventService;
    private final RegistrationService registrationService;
    private final AgentPendingService pendingService;
    private final AgentLogService logService;
    private final List<String> calledTools = new CopyOnWriteArrayList<>();
    private volatile Long createdPendingActionId;

    public AgentTools(Long userId, Long conversationId, EventService eventService,
                      RegistrationService registrationService, AgentPendingService pendingService,
                      AgentLogService logService) {
        this.userId = userId;
        this.conversationId = conversationId;
        this.eventService = eventService;
        this.registrationService = registrationService;
        this.pendingService = pendingService;
        this.logService = logService;
    }

    public List<String> getCalledTools() {
        return List.copyOf(calledTools);
    }

    public Long getCreatedPendingActionId() {
        return createdPendingActionId;
    }

    @Tool(name = "searchEvents", description = "按关键词、分类、标签、开始日期范围查询已发布的活动列表，返回活动 id、标题、分类、地点、主办方、最早开场时间、最晚结束时间、最低票价、总名额、剩余名额、场次数。用于根据用户兴趣、日期和类型筛选活动。")
    public String searchEvents(
            @ToolParam(description = "关键词，可匹配标题、简介、地点、标签，可为空", required = false) String keyword,
            @ToolParam(description = "活动分类，例如 讲座、演出、竞赛、社团，可为空", required = false) String category,
            @ToolParam(description = "开始日期下限，格式 yyyy-MM-dd，可为空", required = false) String dateFrom,
            @ToolParam(description = "开始日期上限，格式 yyyy-MM-dd，可为空", required = false) String dateTo,
            @ToolParam(description = "标签关键词，例如 Java、AI、音乐，可为空", required = false) String tag) {
        String args = "keyword=" + nullToEmpty(keyword) + ", category=" + nullToEmpty(category)
                + ", dateFrom=" + nullToEmpty(dateFrom) + ", dateTo=" + nullToEmpty(dateTo) + ", tag=" + nullToEmpty(tag);
        return run("searchEvents", args, () -> {
            LocalDate from = parseDate(dateFrom);
            LocalDate to = parseDate(dateTo);
            PageResult<EventListItem> page = eventService.listPublished(keyword, category, tag, from, to, 1, 10);
            StringBuilder sb = new StringBuilder();
            sb.append("{\"total\":").append(page.total()).append(",\"items\":[");
            for (int i = 0; i < page.records().size(); i++) {
                EventListItem e = page.records().get(i);
                if (i > 0) {
                    sb.append(',');
                }
                sb.append("{\"eventId\":").append(e.id())
                        .append(",\"title\":").append(JsonUtil.quote(e.title()))
                        .append(",\"category\":").append(JsonUtil.quote(e.category()))
                        .append(",\"tags\":").append(JsonUtil.quote(e.tags() == null ? "" : e.tags()))
                        .append(",\"location\":").append(JsonUtil.quote(e.location() == null ? "" : e.location()))
                        .append(",\"organizer\":").append(JsonUtil.quote(e.organizerOrgName() == null ? "" : e.organizerOrgName()))
                        .append(",\"earliestStart\":").append(JsonUtil.quote(e.earliestStart() == null ? "" : e.earliestStart().format(TIME_FMT)))
                        .append(",\"latestEnd\":").append(JsonUtil.quote(e.latestEnd() == null ? "" : e.latestEnd().format(TIME_FMT)))
                        .append(",\"minPrice\":").append(e.minPrice() == null ? "0" : e.minPrice().toPlainString())
                        .append(",\"totalQuota\":").append(e.totalQuota())
                        .append(",\"remainingQuota\":").append(e.remainingQuota())
                        .append(",\"sessionCount\":").append(e.sessionCount())
                        .append(",\"hasFreeTicket\":").append(e.minPrice() == null || e.minPrice().signum() == 0)
                        .append('}');
            }
            sb.append("]}");
            if (page.records().isEmpty()) {
                return "{\"total\":0,\"items\":[],\"message\":\"没有找到符合条件的已发布活动\"}";
            }
            return sb.toString();
        });
    }

    @Tool(name = "getEventDetails", description = "根据活动 id 查询已发布活动的详情：介绍、参与须知、主办方联系方式、所有场次（时间、场地）以及每个场次下各票种的名称、类型（FREE/PAID）、价格、总名额、剩余名额、每人限购数。用于对比活动与票种、向用户展示准确信息。")
    public String getEventDetails(
            @ToolParam(description = "活动 id（来自 searchEvents 返回的 eventId）") Long eventId) {
        return run("getEventDetails", "eventId=" + eventId, () -> {
            if (eventId == null) {
                throw new BizException(org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode.BAD_REQUEST, "eventId 不能为空");
            }
            EventDetailView d = eventService.getPublishedDetail(eventId);
            StringBuilder sb = new StringBuilder();
            sb.append("{\"eventId\":").append(d.id())
                    .append(",\"title\":").append(JsonUtil.quote(d.title()))
                    .append(",\"category\":").append(JsonUtil.quote(d.category()))
                    .append(",\"tags\":").append(JsonUtil.quote(d.tags() == null ? "" : d.tags()))
                    .append(",\"location\":").append(JsonUtil.quote(d.location() == null ? "" : d.location()))
                    .append(",\"organizerOrgName\":").append(JsonUtil.quote(d.organizerOrgName() == null ? "" : d.organizerOrgName()))
                    .append(",\"organizerContact\":").append(JsonUtil.quote(d.organizerContact() == null ? "" : d.organizerContact()))
                    .append(",\"description\":").append(JsonUtil.quote(d.description() == null ? "" : d.description()))
                    .append(",\"notice\":").append(JsonUtil.quote(d.notice() == null ? "" : d.notice()))
                    .append(",\"sessions\":[");
            List<SessionView> sessions = d.sessions();
            for (int i = 0; i < sessions.size(); i++) {
                SessionView s = sessions.get(i);
                if (i > 0) {
                    sb.append(',');
                }
                sb.append("{\"sessionId\":").append(s.id())
                        .append(",\"venueName\":").append(JsonUtil.quote(s.venueName() == null ? "" : s.venueName()))
                        .append(",\"venueLocation\":").append(JsonUtil.quote(s.venueLocation() == null ? "" : s.venueLocation()))
                        .append(",\"startTime\":").append(JsonUtil.quote(s.startTime().format(TIME_FMT)))
                        .append(",\"endTime\":").append(JsonUtil.quote(s.endTime().format(TIME_FMT)))
                        .append(",\"registrationDeadline\":").append(JsonUtil.quote(s.registrationDeadline().format(TIME_FMT)))
                        .append(",\"ticketTypes\":[");
                List<TicketTypeView> types = s.ticketTypes();
                for (int j = 0; j < types.size(); j++) {
                    TicketTypeView t = types.get(j);
                    if (j > 0) {
                        sb.append(',');
                    }
                    sb.append("{\"ticketTypeId\":").append(t.id())
                            .append(",\"name\":").append(JsonUtil.quote(t.name()))
                            .append(",\"kind\":").append(JsonUtil.quote(t.kind()))
                            .append(",\"price\":").append(t.price().toPlainString())
                            .append(",\"totalQuota\":").append(t.totalQuota())
                            .append(",\"remainingQuota\":").append(t.remainingQuota())
                            .append(",\"maxPerUser\":").append(t.maxPerUser())
                            .append('}');
                }
                sb.append("]}");
            }
            sb.append("]}");
            return sb.toString();
        });
    }

    @Tool(name = "checkTicketAvailability", description = "实时检查指定场次、指定票种当前是否可报名：剩余名额、总名额、价格、报名截止时间、可报名状态、是否已满额、满额时是否可加入候补队列。")
    public String checkTicketAvailability(
            @ToolParam(description = "场次 id（来自 getEventDetails 返回的 sessionId）") Long sessionId,
            @ToolParam(description = "票种 id（来自 getEventDetails 返回的 ticketTypeId）") Long ticketTypeId) {
        return run("checkTicketAvailability", "sessionId=" + sessionId + ", ticketTypeId=" + ticketTypeId, () -> {
            if (sessionId == null || ticketTypeId == null) {
                throw new BizException(org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode.BAD_REQUEST,
                        "sessionId 和 ticketTypeId 不能为空");
            }
            TicketAvailability a = eventService.checkTicketAvailability(sessionId, ticketTypeId);
            return "{\"eventId\":" + a.eventId()
                    + ",\"eventTitle\":" + JsonUtil.quote(a.eventTitle() == null ? "" : a.eventTitle())
                    + ",\"sessionId\":" + a.sessionId()
                    + ",\"venueName\":" + JsonUtil.quote(a.venueName() == null ? "" : a.venueName())
                    + ",\"startTime\":" + JsonUtil.quote(a.startTime().format(TIME_FMT))
                    + ",\"endTime\":" + JsonUtil.quote(a.endTime().format(TIME_FMT))
                    + ",\"registrationDeadline\":" + JsonUtil.quote(a.registrationDeadline().format(TIME_FMT))
                    + ",\"ticketTypeId\":" + a.ticketTypeId()
                    + ",\"ticketTypeName\":" + JsonUtil.quote(a.ticketTypeName())
                    + ",\"kind\":" + JsonUtil.quote(a.kind())
                    + ",\"price\":" + a.price().toPlainString()
                    + ",\"totalQuota\":" + a.totalQuota()
                    + ",\"remainingQuota\":" + a.remainingQuota()
                    + ",\"maxPerUser\":" + a.maxPerUser()
                    + ",\"registrationOpen\":" + a.registrationOpen()
                    + ",\"soldOut\":" + a.soldOut()
                    + ",\"canWaitlist\":" + a.canWaitlist()
                    + "}";
        });
    }

    @Tool(name = "getMyRegistrations", description = "查询当前登录用户自己的有效报名、待支付订单、电子票与候补记录，包含活动标题、场次开始/结束时间、场地、票种、状态。用于判断用户已报名的场次时间，规划无时间冲突的活动组合。")
    public String getMyRegistrations() {
        return run("getMyRegistrations", "userId=currentUser", () -> {
            PageResult<RegistrationView> page = registrationService.listMyRegistrations(userId, null, 1, 50);
            StringBuilder sb = new StringBuilder();
            sb.append("{\"now\":").append(JsonUtil.quote(LocalDateTime.now().format(TIME_FMT)));
            sb.append(",\"total\":").append(page.total()).append(",\"items\":[");
            List<RegistrationView> list = page.records();
            for (int i = 0; i < list.size(); i++) {
                RegistrationView r = list.get(i);
                if (i > 0) {
                    sb.append(',');
                }
                sb.append("{\"registrationId\":").append(r.id())
                        .append(",\"registrationNo\":").append(JsonUtil.quote(r.registrationNo()))
                        .append(",\"eventId\":").append(r.eventId())
                        .append(",\"eventTitle\":").append(JsonUtil.quote(r.eventTitle() == null ? "" : r.eventTitle()))
                        .append(",\"sessionId\":").append(r.sessionId())
                        .append(",\"venueName\":").append(JsonUtil.quote(r.venueName() == null ? "" : r.venueName()))
                        .append(",\"startTime\":").append(JsonUtil.quote(r.startTime() == null ? "" : r.startTime().format(TIME_FMT)))
                        .append(",\"endTime\":").append(JsonUtil.quote(r.endTime() == null ? "" : r.endTime().format(TIME_FMT)))
                        .append(",\"ticketTypeName\":").append(JsonUtil.quote(r.ticketTypeName() == null ? "" : r.ticketTypeName()))
                        .append(",\"kind\":").append(JsonUtil.quote(r.kind() == null ? "" : r.kind()))
                        .append(",\"price\":").append(r.price() == null ? "0" : r.price().toPlainString())
                        .append(",\"status\":").append(JsonUtil.quote(r.status()))
                        .append(",\"orderNo\":").append(JsonUtil.quote(r.orderNo() == null ? "" : r.orderNo()))
                        .append(",\"orderStatus\":").append(JsonUtil.quote(r.orderStatus() == null ? "" : r.orderStatus()))
                        .append(",\"orderExpireAt\":").append(JsonUtil.quote(r.orderExpireAt() == null ? "" : r.orderExpireAt().format(TIME_FMT)))
                        .append(",\"ticketNo\":").append(JsonUtil.quote(r.ticketNo() == null ? "" : r.ticketNo()))
                        .append(",\"ticketStatus\":").append(JsonUtil.quote(r.ticketStatus() == null ? "" : r.ticketStatus()))
                        .append(",\"checkedInAt\":").append(JsonUtil.quote(r.checkedInAt() == null ? "" : r.checkedInAt().format(TIME_FMT)))
                        .append(",\"cancellable\":").append(r.cancellable())
                        .append(",\"refundable\":").append(r.refundable())
                        .append('}');
            }
            sb.append("]}");
            return sb.toString();
        });
    }

    @Tool(name = "createRegistration", description = "当用户明确表达要报名某个活动的某个场次票种时调用：校验名额、资格、限购与时间冲突后生成一条【待确认】报名操作并返回待确认操作编号与摘要。调用后并没有真正报名成功，必须向用户展示摘要并等待用户在前端点击「确认报名」；确认后由后端再执行真实报名。")
    public String createRegistration(
            @ToolParam(description = "活动 id") Long eventId,
            @ToolParam(description = "场次 id") Long sessionId,
            @ToolParam(description = "票种 id") Long ticketTypeId) {
        String args = "eventId=" + eventId + ", sessionId=" + sessionId + ", ticketTypeId=" + ticketTypeId;
        return run("createRegistration", args, () -> {
            if (eventId == null || sessionId == null || ticketTypeId == null) {
                throw new BizException(org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode.BAD_REQUEST,
                        "eventId、sessionId、ticketTypeId 均不能为空");
            }
            PendingActionView view = pendingService.createPendingAction(userId, conversationId, eventId, sessionId, ticketTypeId);
            createdPendingActionId = view.id();
            return "{\"success\":true,\"result\":\"PENDING_CONFIRMATION\",\"pendingActionId\":" + view.id()
                    + ",\"expiresAt\":" + JsonUtil.quote(view.expiresAt().format(TIME_FMT))
                    + ",\"summary\":" + view.summary()
                    + ",\"message\":\"已生成待确认报名操作，尚未真正报名成功。请向用户展示活动、场次、票种、价格、名额摘要，并请用户点击「确认报名」后再执行报名。\"}";
        });
    }

    private String run(String toolName, String args, Supplier<String> action) {
        calledTools.add(toolName);
        long start = System.currentTimeMillis();
        try {
            String result = action.get();
            logService.record(userId, conversationId, toolName, args, result, true, System.currentTimeMillis() - start);
            return result;
        } catch (BizException e) {
            String msg = "业务错误[" + e.getErrorCode().getCode() + "] " + e.getMessage();
            logService.record(userId, conversationId, toolName, args, msg, false, System.currentTimeMillis() - start);
            return "{\"success\":false,\"errorCode\":" + e.getErrorCode().getCode()
                    + ",\"message\":" + JsonUtil.quote(e.getMessage())
                    + ",\"instruction\":\"请如实向用户说明该错误，不要编造成功或替代数据\"}";
        } catch (Exception e) {
            logService.record(userId, conversationId, toolName, args, "工具内部异常: " + e.getClass().getSimpleName(),
                    false, System.currentTimeMillis() - start);
            return "{\"success\":false,\"errorCode\":500,\"message\":\"工具执行异常，请稍后重试\","
                    + "\"instruction\":\"请如实告知用户暂时无法获取数据，不要编造结果\"}";
        }
    }

    private static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(s.strip());
        } catch (DateTimeParseException e) {
            throw new BizException(org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode.BAD_REQUEST,
                    "日期格式应为 yyyy-MM-dd：" + s);
        }
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
