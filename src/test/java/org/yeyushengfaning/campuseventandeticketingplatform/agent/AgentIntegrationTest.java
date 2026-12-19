package org.yeyushengfaning.campuseventandeticketingplatform.agent;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ChatRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ConfirmResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.MessageView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.PendingActionView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ToolLogView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeUpdateRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.OperationResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.PayResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegisterRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegisterResult;
import org.yeyushengfaning.campuseventandeticketingplatform.service.RegistrationService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.ScheduleService;
import org.yeyushengfaning.campuseventandeticketingplatform.support.DbReset;
import reactor.core.publisher.Flux;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AI 智能体集成测试：用可编程的假 AgentChatModel 替换真实的 Spring AI / DeepSeek 调用，
 * 但工具调用、两阶段确认、待确认操作落库、工具日志、会话归属与 SSE 事件全部走真实实现。
 *
 * <p>种子数据：用户 6(student1) 已报名场次 1（免费票 1，余 99）和场次 3；用户 8(student3) 没有任何报名。</p>
 */
@SpringBootTest
@ActiveProfiles("test")
class AgentIntegrationTest {

    // ------------------------------------------------------------------ 假模型

    @TestConfiguration
    static class FakeModelConfig {
        @Bean
        @Primary
        FakeChatModel fakeChatModel() {
            return new FakeChatModel();
        }
    }

    static class FakeChatModel implements AgentChatModel {
        volatile Function<AgentChatPrompt, Flux<String>> handler = p -> Flux.just("好的");
        final List<AgentChatPrompt> prompts = new CopyOnWriteArrayList<>();

        @Override
        public Flux<String> stream(AgentChatPrompt prompt) {
            prompts.add(prompt);
            return handler.apply(prompt);
        }

        void reset() {
            prompts.clear();
            handler = p -> Flux.just("好的");
        }
    }

    @Autowired
    private AgentService agentService;
    @Autowired
    private AgentPendingService pendingService;
    @Autowired
    private AgentLogService logService;
    @Autowired
    private RegistrationService registrationService;
    @Autowired
    private ScheduleService scheduleService;
    @Autowired
    private FakeChatModel fake;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private DbReset dbReset;

    @BeforeEach
    void setUp() {
        dbReset.reset();
        fake.reset();
    }

    private long count(String sql, Object... args) {
        Long v = jdbc.queryForObject(sql, Long.class, args);
        return v == null ? 0 : v;
    }

    private static List<String> names(List<ServerSentEvent<String>> events) {
        return events.stream().map(ServerSentEvent::event).toList();
    }

    private static void assertBiz(ErrorCode expected, Runnable action) {
        BizException e = assertThrows(BizException.class, action::run);
        assertEquals(expected, e.getErrorCode(), e.getMessage());
    }

    // ------------------------------------------------------------------ 工具注解与受控范围

    @Test
    void toolsAreExposedWithDeclarativeAnnotations() {
        List<String> annotated = Arrays.stream(AgentTools.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Tool.class))
                .map(m -> m.getAnnotation(Tool.class).name())
                .sorted()
                .toList();
        assertEquals(List.of("checkTicketAvailability", "createRegistration", "getEventDetails",
                "getMyRegistrations", "searchEvents"), annotated);
        for (Method m : AgentTools.class.getDeclaredMethods()) {
            if (m.isAnnotationPresent(Tool.class)) {
                assertEquals(0, Arrays.stream(m.getParameters()).filter(p -> p.getName().equals("userId")).count(),
                        "工具方法不允许接收模型传入的 userId");
            }
        }
    }

    // ------------------------------------------------------------------ 流式对话

    @Test
    void sseChat_streamsTokens_persistsMessagesAndToolLogs_keepsHistory() throws Exception {
        fake.handler = prompt -> {
            AgentTools tools = (AgentTools) prompt.tools();
            String found = tools.searchEvents("Java", null, null, null, null);
            assertTrue(found.contains("\"eventId\":2"), found);
            assertTrue(found.contains("Java 后端开发实战讲座"), found);
            return Flux.just("根据你的兴趣，", "推荐「Java 后端开发实战讲座」。");
        };

        List<ServerSentEvent<String>> events = agentService.chat(8L, new ChatRequest(null, "推荐 Java 活动"))
                .collectList().block();
        assertNotNull(events);
        assertEquals(List.of("token", "token", "message", "done"), names(events));
        assertEquals("{\"content\":\"根据你的兴趣，\"}", events.get(0).data());
        assertEquals("{\"content\":\"推荐「Java 后端开发实战讲座」。\"}", events.get(1).data());

        String message = events.get(2).data();
        String fullText = "根据你的兴趣，推荐「Java 后端开发实战讲座」。";
        assertEquals(fullText, JsonPath.read(message, "$.content"));
        assertEquals(List.of("searchEvents"), JsonPath.read(message, "$.toolsUsed"));
        assertNull(JsonPath.read(message, "$.pendingActionId"));
        long convId = ((Number) JsonPath.read(message, "$.conversationId")).longValue();
        assertEquals(true, JsonPath.read(events.get(3).data(), "$.success"));

        // 传给模型的提示词：包含系统规则、当前用户消息与受控工具对象
        assertEquals(1, fake.prompts.size());
        AgentChatModel.AgentChatPrompt sent = fake.prompts.get(0);
        assertEquals("推荐 Java 活动", sent.userMessage());
        assertTrue(sent.systemPrompt().contains("严禁编造"), "系统提示词必须约束不得编造数据");
        assertTrue(sent.systemPrompt().contains("确认报名"), "系统提示词必须要求两阶段确认");
        assertTrue(sent.tools() instanceof AgentTools);
        assertTrue(sent.history().isEmpty());

        // 会话与消息落库
        List<MessageView> messages = agentService.getMessages(8L, convId);
        assertEquals(2, messages.size());
        assertEquals("user", messages.get(0).role());
        assertEquals("推荐 Java 活动", messages.get(0).content());
        assertEquals("assistant", messages.get(1).role());
        assertEquals(fullText, messages.get(1).content());
        assertEquals(1, agentService.listConversations(8L).size());
        // 其他用户看不到该会话
        assertBiz(ErrorCode.NOT_FOUND, () -> agentService.getMessages(9L, convId));

        // 工具调用日志
        List<ToolLogView> logs = agentService.listToolLogs(8L, 1, 10).records();
        assertEquals(1, logs.size());
        assertEquals("searchEvents", logs.get(0).toolName());
        assertTrue(logs.get(0).success());
        assertTrue(logs.get(0).argumentsSummary().contains("keyword=Java"));
        assertTrue(logs.get(0).resultSummary().contains("Java 后端开发实战讲座"));

        // 第二轮带上 conversationId：历史含前两轮消息，会话不新增
        fake.handler = prompt -> {
            assertEquals(2, prompt.history().size());
            assertEquals("user", prompt.history().get(0).role());
            assertEquals("assistant", prompt.history().get(1).role());
            return Flux.just("这是第二轮回答");
        };
        List<ServerSentEvent<String>> second = agentService.chat(8L, new ChatRequest(convId, "再详细一点"))
                .collectList().block();
        assertEquals("{\"content\":\"这是第二轮回答\"}", second.get(0).data());
        assertEquals(1, agentService.listConversations(8L).size());
        assertEquals(4, agentService.getMessages(8L, convId).size());
        assertEquals(2, fake.prompts.size());
    }

    // ------------------------------------------------------------------ 工具权限边界

    @Test
    void agentTools_onlySeeCurrentUsersData_andOnlyPublishedEvents() {
        fake.handler = prompt -> {
            AgentTools tools = (AgentTools) prompt.tools();
            // 当前用户 8 没有报名，绝看不到用户 6 的种子报名/电子票
            String mine = tools.getMyRegistrations();
            assertTrue(mine.contains("\"total\":0"), mine);
            assertFalse(mine.contains("TK26121800000001"), "工具不应返回其他用户的电子票");
            assertFalse(mine.contains("校园歌手大赛决赛"), "工具不应返回其他用户的报名");

            // 活动检索只返回已发布活动，不泄露待审核活动 4
            String found = tools.searchEvents(null, null, null, null, null);
            assertTrue(found.contains("校园歌手大赛决赛"));
            assertTrue(found.contains("Java 后端开发实战讲座"));
            assertFalse(found.contains("社团招新嘉年华"), "待审核活动不能出现在检索结果中");
            // 关键字无匹配时如实返回空结果
            assertTrue(tools.searchEvents("不存在的活动XYZ", null, null, null, null).contains("\"total\":0"));

            // 活动详情 / 余票
            String detail = tools.getEventDetails(1L);
            assertTrue(detail.contains("决赛免费观众票") && detail.contains("VIP 前排付费票"), detail);
            String avail = tools.checkTicketAvailability(1L, 1L);
            assertTrue(avail.contains("\"remainingQuota\":99") && avail.contains("\"soldOut\":false"), avail);

            // 未发布活动详情 → 业务错误被包装成 JSON，不抛异常
            String unpublished = tools.getEventDetails(4L);
            assertTrue(unpublished.contains("\"success\":false"), unpublished);
            assertTrue(unpublished.contains("\"errorCode\":1013"), unpublished);
            assertTrue(unpublished.contains("不要编造"), unpublished);

            // 参数错误（sessionId 与 ticketTypeId 不匹配、无效日期）
            String wrongPair = tools.checkTicketAvailability(1L, 6L);
            assertTrue(wrongPair.contains("\"success\":false"), wrongPair);
            assertTrue(tools.searchEvents(null, null, "2026/12/01", null, null).contains("\"success\":false"));
            return Flux.just("查询完成");
        };
        List<ServerSentEvent<String>> events = agentService.chat(8L, new ChatRequest(null, "帮我看看有什么活动"))
                .collectList().block();
        assertEquals(List.of("token", "message", "done"), names(events));
        List<ToolLogView> logs = agentService.listToolLogs(8L, 1, 20).records();
        assertEquals(8, logs.size(), "每次工具调用都应有日志");
        // 失败调用的日志标记 success=false
        long failed = logs.stream().filter(l -> !l.success()).count();
        assertEquals(3, failed, "未发布活动 + 票种场次不匹配 + 日期格式错误 共 3 次失败");
        // 日志按用户隔离
        assertEquals(0, agentService.listToolLogs(9L, 1, 20).total());
    }

    // ------------------------------------------------------------------ 两阶段确认

    @Test
    void createRegistration_onlyCreatesPendingAction_thenConfirmExecutesOnceAndIdempotently() throws Exception {
        fake.handler = prompt -> {
            AgentTools tools = (AgentTools) prompt.tools();
            String result = tools.createRegistration(1L, 1L, 1L);
            assertTrue(result.contains("\"success\":true"), result);
            assertTrue(result.contains("\"result\":\"PENDING_CONFIRMATION\""), result);
            assertTrue(result.contains("尚未真正报名成功"), result);
            return Flux.just("我已为你生成待确认报名，请核对信息后点击「确认报名」。");
        };

        List<ServerSentEvent<String>> events = agentService.chat(8L, new ChatRequest(null, "帮我报名歌手大赛决赛免费票"))
                .collectList().block();
        assertEquals(List.of("token", "message", "pendingAction", "done"), names(events));
        String message = events.get(1).data();
        assertEquals(List.of("createRegistration"), JsonPath.read(message, "$.toolsUsed"));
        long pendingId = ((Number) JsonPath.read(message, "$.pendingActionId")).longValue();
        String pendingEvent = events.get(2).data();
        assertEquals(pendingId, ((Number) JsonPath.read(pendingEvent, "$.id")).longValue());
        assertEquals("PENDING", JsonPath.read(pendingEvent, "$.status"));
        assertEquals("校园歌手大赛决赛", JsonPath.read(pendingEvent, "$.eventTitle"));
        assertEquals("决赛免费观众票", JsonPath.read(pendingEvent, "$.ticketTypeName"));
        assertEquals("FREE", JsonPath.read(pendingEvent, "$.kind"));
        assertTrue(((String) JsonPath.read(pendingEvent, "$.summary")).contains("校园歌手大赛决赛"));

        // 关键：第一阶段只生成待确认操作，没有真正报名、没有出票、没有扣名额、没有成功通知
        assertEquals(0, count("SELECT COUNT(*) FROM registrations WHERE user_id = 8"));
        assertEquals(0, count("SELECT COUNT(*) FROM tickets WHERE user_id = 8"));
        assertEquals(0, count("SELECT COUNT(*) FROM notifications WHERE user_id = 8 AND type = 'REGISTRATION_SUCCESS'"));
        assertEquals(1, count("SELECT COUNT(*) FROM agent_pending_actions WHERE id = ? AND status = 'PENDING' AND registration_id IS NULL", pendingId));
        assertEquals(99, count("SELECT remaining_quota FROM ticket_types WHERE id = 1"));
        assertEquals(1, agentService.listPending(8L).size());
        assertEquals("PENDING", agentService.getPending(8L, pendingId).status());

        // 他人不能查看/确认/取消该待确认操作
        assertBiz(ErrorCode.FORBIDDEN, () -> agentService.getPending(9L, pendingId));
        assertBiz(ErrorCode.FORBIDDEN, () -> agentService.confirm(9L, pendingId));
        assertBiz(ErrorCode.FORBIDDEN, () -> agentService.cancel(9L, pendingId));
        assertEquals(0, count("SELECT COUNT(*) FROM registrations WHERE user_id = 9"));

        // 第二阶段：用户显式确认后才真正报名出票
        ConfirmResult confirmed = agentService.confirm(8L, pendingId);
        assertEquals("CONFIRMED", confirmed.status());
        assertEquals("CONFIRMED", confirmed.registrationStatus());
        assertNotNull(confirmed.registrationId());
        assertNotNull(confirmed.registrationNo());
        assertTrue(confirmed.ticketNo() != null && confirmed.ticketNo().startsWith("TK"));
        assertTrue(confirmed.qrContent() != null && confirmed.qrContent().startsWith("CAMPUS-TICKET:"));
        assertTrue(confirmed.qrImageBase64() != null && confirmed.qrImageBase64().startsWith("data:image/png;base64,"));
        assertEquals(1, count("SELECT COUNT(*) FROM registrations WHERE user_id = 8 AND status = 'CONFIRMED'"));
        assertEquals(1, count("SELECT COUNT(*) FROM tickets WHERE user_id = 8 AND status = 'VALID'"));
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = 8 AND type = 'REGISTRATION_SUCCESS'"));
        assertEquals(98, count("SELECT remaining_quota FROM ticket_types WHERE id = 1"));
        assertEquals(confirmed.registrationId().longValue(), count("SELECT registration_id FROM agent_pending_actions WHERE id = ?", pendingId));
        assertEquals("CONFIRMED", jdbc.queryForObject("SELECT status FROM agent_pending_actions WHERE id = ?", String.class, pendingId));
        assertTrue(agentService.listPending(8L).isEmpty());

        // 重复确认幂等：返回同一报名与票号，不重复扣名额
        ConfirmResult replay = agentService.confirm(8L, pendingId);
        assertEquals(confirmed.registrationId(), replay.registrationId());
        assertEquals(confirmed.ticketNo(), replay.ticketNo());
        assertEquals(1, count("SELECT COUNT(*) FROM registrations WHERE user_id = 8"));
        assertEquals(1, count("SELECT COUNT(*) FROM tickets WHERE user_id = 8"));
        assertEquals(98, count("SELECT remaining_quota FROM ticket_types WHERE id = 1"));

        // 已确认的待确认操作不可取消
        assertBiz(ErrorCode.PENDING_PROCESSED, () -> agentService.cancel(8L, pendingId));
        // 不存在的待确认操作 → 404
        assertBiz(ErrorCode.NOT_FOUND, () -> agentService.confirm(8L, 999999L));
        assertBiz(ErrorCode.NOT_FOUND, () -> agentService.cancel(8L, 999999L));
        // 操作后工具日志齐全（createRegistration 成功 1 条）
        List<ToolLogView> logs = agentService.listToolLogs(8L, 1, 10).records();
        assertEquals(1, logs.size());
        assertEquals("createRegistration", logs.get(0).toolName());
        assertTrue(logs.get(0).success());
    }

    @Test
    void agentChatTool_createRegistration_reusesExistingPendingAction() {
        Long first = pendingService.createPendingAction(8L, null, 1L, 1L, 1L).id();
        Long second = pendingService.createPendingAction(8L, null, 1L, 1L, 1L).id();
        assertEquals(first, second, "同一用户同一票种存在未过期待确认操作时应复用");
        assertEquals(1, count("SELECT COUNT(*) FROM agent_pending_actions WHERE user_id = 8"));
    }

    @Test
    void confirmPaidTicket_createsPendingOrder_thenPaymentCompletesTicket() {
        PendingActionView view = pendingService.createPendingAction(9L, null, 1L, 1L, 2L);
        assertEquals("PAID", view.kind());
        ConfirmResult confirmed = agentService.confirm(9L, view.id());
        assertEquals("PENDING_PAYMENT", confirmed.registrationStatus());
        assertNotNull(confirmed.orderNo());
        assertEquals(0, new java.math.BigDecimal("39").compareTo(confirmed.orderAmount()));
        assertNotNull(confirmed.orderExpireAt());
        assertNull(confirmed.ticketNo());
        assertNull(confirmed.qrContent());
        assertEquals(19, count("SELECT remaining_quota FROM ticket_types WHERE id = 2"));
        assertEquals("PENDING_PAYMENT", jdbc.queryForObject("SELECT status FROM registrations WHERE id = ?", String.class, confirmed.registrationId()));
        assertEquals("PENDING_PAYMENT", jdbc.queryForObject("SELECT status FROM orders WHERE order_no = ?", String.class, confirmed.orderNo()));
        // 重复确认只重放同一待支付订单
        ConfirmResult replay = agentService.confirm(9L, view.id());
        assertEquals(confirmed.orderNo(), replay.orderNo());
        assertEquals(confirmed.registrationId(), replay.registrationId());
        assertEquals(1, count("SELECT COUNT(*) FROM orders WHERE user_id = 9"));
        // 支付后出票
        PayResult paid = registrationService.pay(9L, confirmed.orderNo(), "agent-paid-1");
        assertEquals("PAID", paid.status());
        assertNotNull(paid.ticketNo());
        assertTrue(paid.qrContent().startsWith("CAMPUS-TICKET:"));
        assertEquals(19, count("SELECT remaining_quota FROM ticket_types WHERE id = 2"));
        assertEquals("CONFIRMED", jdbc.queryForObject("SELECT status FROM registrations WHERE id = ?", String.class, confirmed.registrationId()));
    }

    @Test
    void cancelPendingAction_isIdempotent_andBlocksLaterConfirm() {
        PendingActionView view = pendingService.createPendingAction(10L, null, 1L, 1L, 1L);
        OperationResult cancelled = agentService.cancel(10L, view.id());
        assertEquals("CANCELLED", cancelled.status());
        assertEquals("CANCELLED", jdbc.queryForObject("SELECT status FROM agent_pending_actions WHERE id = ?", String.class, view.id()));
        // 再次取消幂等返回成功
        assertEquals("CANCELLED", agentService.cancel(10L, view.id()).status());
        // 已取消后确认 → 1019，不产生报名
        assertBiz(ErrorCode.PENDING_PROCESSED, () -> agentService.confirm(10L, view.id()));
        assertEquals(0, count("SELECT COUNT(*) FROM registrations WHERE user_id = 10"));
        assertEquals("CANCELLED", agentService.getPending(10L, view.id()).status());
        assertTrue(agentService.listPending(10L).isEmpty());
        assertEquals(99, count("SELECT remaining_quota FROM ticket_types WHERE id = 1"));
    }

    @Test
    void expiredPendingAction_isRejectedWith1018_andCanBeRecreated() {
        PendingActionView first = pendingService.createPendingAction(10L, null, 1L, 1L, 1L);
        jdbc.update("UPDATE agent_pending_actions SET expires_at = DATE_SUB(NOW(), INTERVAL 1 MINUTE) WHERE id = ?", first.id());
        // 视图中状态已过期，未过期列表不再返回
        assertEquals("EXPIRED", agentService.getPending(10L, first.id()).status());
        assertTrue(agentService.listPending(10L).isEmpty());
        // 确认已过期操作 → 1018 并落库为 EXPIRED
        assertBiz(ErrorCode.PENDING_EXPIRED, () -> agentService.confirm(10L, first.id()));
        assertEquals("EXPIRED", jdbc.queryForObject("SELECT status FROM agent_pending_actions WHERE id = ?", String.class, first.id()));
        assertEquals(0, count("SELECT COUNT(*) FROM registrations WHERE user_id = 10"));
        // 取消已过期操作 → 1018
        assertBiz(ErrorCode.PENDING_EXPIRED, () -> agentService.cancel(10L, first.id()));

        // 过期后重新发起：生成新的待确认操作，可正常确认
        PendingActionView second = pendingService.createPendingAction(10L, null, 1L, 1L, 1L);
        assertNotEquals(first.id(), second.id());
        assertEquals("CONFIRMED", agentService.confirm(10L, second.id()).status());
        assertEquals(98, count("SELECT remaining_quota FROM ticket_types WHERE id = 1"));

        // 定时清理：把另一个待确认操作置为过期，expireOverdue 将其标记 EXPIRED
        PendingActionView third = pendingService.createPendingAction(8L, null, 2L, 3L, 4L);
        assertEquals(0, pendingService.expireOverdue(), "未过期的待确认操作不应被清理");
        jdbc.update("UPDATE agent_pending_actions SET expires_at = DATE_SUB(NOW(), INTERVAL 1 MINUTE) WHERE id = ?", third.id());
        assertEquals(1, pendingService.expireOverdue());
        assertEquals("EXPIRED", jdbc.queryForObject("SELECT status FROM agent_pending_actions WHERE id = ?", String.class, third.id()));
        assertBiz(ErrorCode.PENDING_EXPIRED, () -> agentService.confirm(8L, third.id()));
    }

    @Test
    void createRegistration_whenSoldOut_returnsToolErrorJson_withoutPendingAction() {
        scheduleService.updateTicketType(3L, 6L, new TicketTypeUpdateRequest(null, null, 1, null));
        RegisterResult holder = registrationService.register(6L, new RegisterRequest(5L, 6L, "agent-soldout-holder"));
        assertEquals("CONFIRMED", holder.status());
        assertEquals(0, count("SELECT remaining_quota FROM ticket_types WHERE id = 6"));

        fake.handler = prompt -> {
            AgentTools tools = (AgentTools) prompt.tools();
            String result = tools.createRegistration(3L, 5L, 6L);
            assertTrue(result.contains("\"success\":false"), result);
            assertTrue(result.contains("\"errorCode\":1001"), result);
            assertTrue(result.contains("不要编造成功"), result);
            assertNull(tools.getCreatedPendingActionId(), "名额已满时不得生成待确认操作");
            return Flux.just("该票种名额已满，你可以加入候补队列等待名额释放。");
        };
        List<ServerSentEvent<String>> events = agentService.chat(8L, new ChatRequest(null, "帮我报名竞赛免费票"))
                .collectList().block();
        assertEquals(List.of("token", "message", "done"), names(events));
        String message = events.get(1).data();
        assertNull(JsonPath.read(message, "$.pendingActionId"));
        assertEquals(List.of("createRegistration"), JsonPath.read(message, "$.toolsUsed"));
        assertEquals(0, count("SELECT COUNT(*) FROM agent_pending_actions"));
        assertEquals(0, count("SELECT COUNT(*) FROM registrations WHERE user_id = 8"));
        List<ToolLogView> logs = agentService.listToolLogs(8L, 1, 10).records();
        assertEquals(1, logs.size());
        assertFalse(logs.get(0).success());
        assertTrue(logs.get(0).resultSummary().contains("1001"));
    }

    @Test
    void confirmPending_whenQuotaTakenMeanwhile_failsWithSoldOut_andStaysPending() {
        // 生成待确认操作时还有余票（票种 6 名额 1）
        scheduleService.updateTicketType(3L, 6L, new TicketTypeUpdateRequest(null, null, 1, null));
        PendingActionView view = pendingService.createPendingAction(8L, null, 3L, 5L, 6L);
        // 在用户确认前，名额被其他用户抢走
        registrationService.register(6L, new RegisterRequest(5L, 6L, "steal-quota"));
        // 确认时后端二次校验名额 → 1001，不产生报名，待确认操作仍为 PENDING（可重试或取消）
        assertBiz(ErrorCode.SOLD_OUT, () -> agentService.confirm(8L, view.id()));
        assertEquals(0, count("SELECT COUNT(*) FROM registrations WHERE user_id = 8"));
        assertEquals("PENDING", jdbc.queryForObject("SELECT status FROM agent_pending_actions WHERE id = ?", String.class, view.id()));
        assertEquals(0, count("SELECT COUNT(*) FROM tickets WHERE user_id = 8"));
    }

    @Test
    void confirmPending_whenTimeConflict_failsWith1003_andStaysPending() {
        // 用户 8 先有一个场次 1 的报名（12-26 19:00~21:00）
        registrationService.register(8L, new RegisterRequest(1L, 1L, "conflict-base"));
        // 种子数据中无冲突的场次 3（12-24 14:00~16:00）先建待确认；随后把场次 3 时间改到与场次 1 重叠
        PendingActionView view = pendingService.createPendingAction(8L, null, 2L, 3L, 4L);
        jdbc.update("UPDATE event_sessions SET start_time = '2026-12-26 20:00:00', end_time = '2026-12-26 22:00:00' WHERE id = 3");
        assertBiz(ErrorCode.TIME_CONFLICT, () -> agentService.confirm(8L, view.id()));
        assertEquals("PENDING", jdbc.queryForObject("SELECT status FROM agent_pending_actions WHERE id = ?", String.class, view.id()));
        assertEquals(1, count("SELECT COUNT(*) FROM registrations WHERE user_id = 8 AND status = 'CONFIRMED'"));
    }

    // ------------------------------------------------------------------ 异常与归属

    @Test
    void modelFailureAfterPartialTokens_emitsError1101AndDoneFalse() {
        fake.handler = prompt -> Flux.concat(Flux.just("部分输出"), Flux.error(new RuntimeException("upstream timeout")));
        List<ServerSentEvent<String>> events = agentService.chat(8L, new ChatRequest(null, "你好"))
                .collectList().block();
        assertNotNull(events);
        assertEquals(List.of("token", "error", "done"), names(events));
        assertEquals("{\"content\":\"部分输出\"}", events.get(0).data());
        String error = events.get(1).data();
        assertEquals(1101, ((Number) JsonPath.read(error, "$.code")).intValue());
        assertNotNull(JsonPath.read(error, "$.conversationId"));
        assertEquals(false, JsonPath.read(events.get(2).data(), "$.success"));
        // 已有会话与用户消息，但失败时不写入伪造的助手回复
        long convId = ((Number) JsonPath.read(error, "$.conversationId")).longValue();
        List<MessageView> messages = agentService.getMessages(8L, convId);
        assertEquals(1, messages.size());
        assertEquals("user", messages.get(0).role());
    }

    @Test
    void conversationOwnership_andDeletion() {
        fake.handler = p -> Flux.just("第一轮回复");
        List<ServerSentEvent<String>> first = agentService.chat(8L, new ChatRequest(null, "我的第一个会话"))
                .collectList().block();
        long convId = ((Number) JsonPath.read(first.get(1).data(), "$.conversationId")).longValue();
        assertEquals(1, agentService.listConversations(8L).size());
        assertEquals(0, agentService.listConversations(9L).size());

        // 他人不可读取、删除，也不能在对话中续写别人的会话
        assertBiz(ErrorCode.NOT_FOUND, () -> agentService.getMessages(9L, convId));
        assertBiz(ErrorCode.NOT_FOUND, () -> agentService.deleteConversation(9L, convId));
        List<ServerSentEvent<String>> hijack = agentService.chat(9L, new ChatRequest(convId, "继续这个会话"))
                .collectList().block();
        assertEquals(List.of("error", "done"), names(hijack));
        assertEquals(404, ((Number) JsonPath.read(hijack.get(0).data(), "$.code")).intValue());
        assertEquals(false, JsonPath.read(hijack.get(1).data(), "$.success"));
        assertEquals(2, agentService.getMessages(8L, convId).size());

        // 本人删除：消息一并清理
        agentService.deleteConversation(8L, convId);
        assertTrue(agentService.listConversations(8L).isEmpty());
        assertEquals(0, count("SELECT COUNT(*) FROM agent_messages WHERE conversation_id = ?", convId));
    }

    @Test
    void toolLogs_maskPhoneNumbersAndTruncateLongContent() {
        String longResult = "联系 13912345678 报名，" + "甲".repeat(2500);
        logService.record(8L, null, "unitTool", "phone=13912345678", longResult, true, 12);
        ToolLogView log = agentService.listToolLogs(8L, 1, 10).records().get(0);
        assertEquals("phone=139****5678", log.argumentsSummary());
        assertTrue(log.resultSummary().contains("139****5678"));
        assertFalse(log.resultSummary().contains("13912345678"));
        assertTrue(log.argumentsSummary().length() <= 951);
        assertTrue(log.resultSummary().contains("…"), "超长结果应被截断");
        assertTrue(log.resultSummary().length() <= 1901);
        assertEquals(12L, log.durationMs());
        // 通过 HTTP 也能查询到（归属当前用户）
        assertEquals(1, agentService.listToolLogs(8L, 1, 10).total());
        assertEquals(0, agentService.listToolLogs(9L, 1, 10).total());
    }
}
