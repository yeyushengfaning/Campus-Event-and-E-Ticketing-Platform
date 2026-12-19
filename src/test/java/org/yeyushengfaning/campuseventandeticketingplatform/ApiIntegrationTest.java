package org.yeyushengfaning.campuseventandeticketingplatform;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.yeyushengfaning.campuseventandeticketingplatform.support.DbReset;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP 接口层集成测试（MockMvc，真实 Security 过滤器链 + 真实 Service/MySQL/Redis）：
 * 登录与 JWT、角色 403、未登录 401、参数校验、统一响应结构、OpenAPI 文档，
 * 以及报名/支付/退票/核验/统计导出/审核/用户管理/通知的主要 REST 流程。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiIntegrationTest {

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DbReset dbReset;

    @BeforeEach
    void setUp() {
        dbReset.reset();
    }

    // ------------------------------------------------------------------ 工具

    private String login(String username) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Object token = JsonPath.read(body, "$.data.token");
        assertNotNull(token);
        return token.toString();
    }

    private static String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static int code(String json) {
        return ((Number) JsonPath.read(json, "$.code")).intValue();
    }

    // ------------------------------------------------------------------ 认证与注册

    @Test
    void register_thenLoginAndMe_returnsJwtAndParticipantRole() throws Exception {
        String reg = body(mvc.perform(post("/api/auth/register").contentType(JSON)
                        .content("{\"username\":\"newbie2024\",\"password\":\"abc12345\",\"nickname\":\"新同学\","
                                + "\"studentNo\":\"20249999\",\"phone\":\"13712345678\",\"email\":\"newbie@campus.edu.cn\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.user.role").value("PARTICIPANT"))
                .andExpect(jsonPath("$.data.user.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.user.password").doesNotExist())
                .andReturn());
        String token = JsonPath.read(reg, "$.data.token").toString();

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.username").value("newbie2024"))
                .andExpect(jsonPath("$.data.studentNo").value("20249999"));

        // 重复用户名 / 重复学号 → 409 业务码
        String dupUser = body(mvc.perform(post("/api/auth/register").contentType(JSON)
                        .content("{\"username\":\"newbie2024\",\"password\":\"abc12345\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(409, code(dupUser));
        String dupNo = body(mvc.perform(post("/api/auth/register").contentType(JSON)
                        .content("{\"username\":\"another2024\",\"password\":\"abc12345\",\"studentNo\":\"20249999\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(409, code(dupNo));

        // 登录后修改资料
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/auth/profile")
                        .header("Authorization", "Bearer " + token).contentType(JSON)
                        .content("{\"nickname\":\"改名后的同学\",\"email\":\"changed@campus.edu.cn\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.nickname").value("改名后的同学"));
    }

    @Test
    void register_cannotEscalateRole() throws Exception {
        // 即使请求体附带 role 字段，也只能注册为 PARTICIPANT（或直接被拒绝为 400），绝不产生高权限账号
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(JSON)
                        .content("{\"username\":\"eviladmin\",\"password\":\"abc12345\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk()).andReturn();
        String json = body(r);
        if (code(json) == 0) {
            assertEquals("PARTICIPANT", JsonPath.read(json, "$.data.user.role"));
        } else {
            assertEquals(400, code(json));
        }
        // 管理员创建的用户才能带角色
        String admin = login("admin");
        mvc.perform(post("/api/admin/users").header("Authorization", "Bearer " + admin).contentType(JSON)
                        .content("{\"username\":\"verifier3\",\"password\":\"123456\",\"role\":\"VERIFIER\",\"nickname\":\"核验员小张\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.role").value("VERIFIER"));
    }

    @Test
    void login_wrongPassword_andDisabledAccount_areRejected() throws Exception {
        String bad = body(mvc.perform(post("/api/auth/login").contentType(JSON)
                        .content("{\"username\":\"student1\",\"password\":\"wrong-pass\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(401, code(bad));

        // 禁用后无法登录，已签发的旧 token 也失效（JwtAuthFilter 每次查库校验状态）
        String student = login("student3");
        String admin = login("admin");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/admin/users/8/status")
                        .header("Authorization", "Bearer " + admin).contentType(JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + student))
                .andExpect(status().isUnauthorized());
        String disabledLogin = body(mvc.perform(post("/api/auth/login").contentType(JSON)
                        .content("{\"username\":\"student3\",\"password\":\"123456\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(403, code(disabledLogin));
    }

    // ------------------------------------------------------------------ 未登录 / 越权 / 校验

    @Test
    void unauthenticatedAndInvalidToken_return401UnifiedBody() throws Exception {
        mvc.perform(get("/api/registrations/my"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.data").doesNotExist());
        mvc.perform(get("/api/registrations/my").header("Authorization", "Bearer not-a-real-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        // 公开活动发现接口无需登录
        mvc.perform(get("/api/events")).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(4));
        // 其他业务接口仍需登录
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/agent/conversations")).andExpect(status().isUnauthorized());
    }

    @Test
    void roleIsolation_returns403_forCrossRoleAccess() throws Exception {
        String participant = login("student3");
        String organizer = login("organizer1");
        String verifier = login("verifier1");

        // 参与者不能访问三端后台接口
        mvc.perform(get("/api/organizer/events").header("Authorization", "Bearer " + participant))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        mvc.perform(get("/api/verifier/sessions").header("Authorization", "Bearer " + participant))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        mvc.perform(get("/api/admin/overview").header("Authorization", "Bearer " + participant))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
        // 组织者不能访问核验与管理端；核验员不能访问组织者端
        mvc.perform(get("/api/verifier/sessions").header("Authorization", "Bearer " + organizer))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + organizer))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/organizer/events").header("Authorization", "Bearer " + verifier))
                .andExpect(status().isForbidden());
    }

    @Test
    void validationErrors_return400WithFieldMessage() throws Exception {
        String token = login("student3");
        // 缺少票种字段
        String missingTicket = body(mvc.perform(post("/api/registrations")
                        .header("Authorization", "Bearer " + token).contentType(JSON)
                        .content("{\"sessionId\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(400)).andReturn());
        assertTrue(missingTicket.contains("ticketTypeId"), missingTicket);
        // 注册：邮箱格式错误 + 密码过短
        String badEmail = body(mvc.perform(post("/api/auth/register").contentType(JSON)
                        .content("{\"username\":\"validuser\",\"password\":\"abc12345\",\"email\":\"not-an-email\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(400)).andReturn());
        assertTrue(badEmail.contains("email"), badEmail);
        String shortPwd = body(mvc.perform(post("/api/auth/register").contentType(JSON)
                        .content("{\"username\":\"validuser\",\"password\":\"123\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(400)).andReturn());
        assertTrue(shortPwd.contains("password"), shortPwd);
        // 非法 JSON → 400 统一结构
        mvc.perform(post("/api/auth/login").contentType(JSON).content("{bad json"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    // ------------------------------------------------------------------ 活动发现

    @Test
    void publicEventDiscovery_filtersAndHidesUnpublishedEvents() throws Exception {
        mvc.perform(get("/api/events").param("keyword", "Java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(2));
        mvc.perform(get("/api/events").param("category", "讲座"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));
        mvc.perform(get("/api/events").param("tag", "AI"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(5));
        mvc.perform(get("/api/events/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        // 待审核活动 4 不可公开查看
        String hidden = body(mvc.perform(get("/api/events/4")).andExpect(status().isOk()).andReturn());
        assertEquals(1013, code(hidden));
        // 已发布活动详情包含场次与票种实时余量
        mvc.perform(get("/api/events/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.title").value("校园歌手大赛决赛"))
                .andExpect(jsonPath("$.data.sessions[0].ticketTypes[0].remainingQuota").value(99));
        // 场地列表需要登录
        mvc.perform(get("/api/venues")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/venues").header("Authorization", "Bearer " + login("organizer1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(4));
    }

    // ------------------------------------------------------------------ 报名 / 支付 / 退票

    @Test
    void httpRegistration_freeTicket_idempotentCancelAndOwnership() throws Exception {
        String student = login("student3"); // 用户 8
        String first = body(mvc.perform(post("/api/registrations")
                        .header("Authorization", "Bearer " + student).contentType(JSON)
                        .content("{\"sessionId\":1,\"ticketTypeId\":1,\"idempotencyKey\":\"http-free-1\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.qrContent").isNotEmpty())
                .andExpect(jsonPath("$.data.qrImageBase64").isNotEmpty())
                .andReturn());
        Number regId = JsonPath.read(first, "$.data.registrationId");
        String ticketNo = JsonPath.read(first, "$.data.ticketNo");

        // 同一幂等键重放：返回同一条报名，不重复扣名额
        String replay = body(mvc.perform(post("/api/registrations")
                        .header("Authorization", "Bearer " + student).contentType(JSON)
                        .content("{\"sessionId\":1,\"ticketTypeId\":1,\"idempotencyKey\":\"http-free-1\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(regId.longValue(), ((Number) JsonPath.read(replay, "$.data.registrationId")).longValue());
        assertEquals(ticketNo, JsonPath.read(replay, "$.data.ticketNo"));

        // 不同幂等键重复报名同一场次 → 1002
        String dup = body(mvc.perform(post("/api/registrations")
                        .header("Authorization", "Bearer " + student).contentType(JSON)
                        .content("{\"sessionId\":1,\"ticketTypeId\":2,\"idempotencyKey\":\"http-dup-2\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(1002, code(dup));

        // 我的报名列表、详情
        mvc.perform(get("/api/registrations/my").header("Authorization", "Bearer " + student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].ticketNo").value(ticketNo));
        mvc.perform(get("/api/registrations/" + regId).header("Authorization", "Bearer " + student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancellable").value(true))
                .andExpect(jsonPath("$.data.refundable").value(false));

        // 他人不可查看，也不可取消（统一返回 404，不泄露他人报名是否存在）
        String other = login("student4");
        mvc.perform(get("/api/registrations/" + regId).header("Authorization", "Bearer " + other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(404));
        mvc.perform(post("/api/registrations/" + regId + "/cancel").header("Authorization", "Bearer " + other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(404));

        // 取消成功并回补名额
        mvc.perform(post("/api/registrations/" + regId + "/cancel").header("Authorization", "Bearer " + student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
        mvc.perform(get("/api/events/1"))
                .andExpect(jsonPath("$.data.sessions[0].ticketTypes[0].remainingQuota").value(99));
    }

    @Test
    void httpPaidFlow_registerPayIdempotentRefund() throws Exception {
        String student = login("student3");
        String reg = body(mvc.perform(post("/api/registrations")
                        .header("Authorization", "Bearer " + student).contentType(JSON)
                        .content("{\"sessionId\":1,\"ticketTypeId\":2,\"idempotencyKey\":\"http-paid-1\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.data.orderNo").isNotEmpty())
                .andExpect(jsonPath("$.data.orderAmount").value(39.0))
                .andReturn());
        String orderNo = JsonPath.read(reg, "$.data.orderNo");
        Number regId = JsonPath.read(reg, "$.data.registrationId");

        // 待支付状态可取消
        mvc.perform(get("/api/registrations/" + regId).header("Authorization", "Bearer " + student))
                .andExpect(jsonPath("$.data.cancellable").value(true));

        // 模拟支付（同一幂等键重放返回同一支付结果）
        String pay1 = body(mvc.perform(post("/api/orders/" + orderNo + "/pay")
                        .header("Authorization", "Bearer " + student).contentType(JSON)
                        .content("{\"idempotencyKey\":\"http-pay-1\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.ticketNo").isNotEmpty())
                .andReturn());
        String pay2 = body(mvc.perform(post("/api/orders/" + orderNo + "/pay")
                        .header("Authorization", "Bearer " + student).contentType(JSON)
                        .content("{\"idempotencyKey\":\"http-pay-1\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(JsonPath.read(pay1, "$.data.paymentNo").toString(), JsonPath.read(pay2, "$.data.paymentNo").toString());
        assertEquals(JsonPath.read(pay1, "$.data.ticketNo").toString(), JsonPath.read(pay2, "$.data.ticketNo").toString());

        // 已支付订单换幂等键再次支付 → 1010
        String again = body(mvc.perform(post("/api/orders/" + orderNo + "/pay")
                        .header("Authorization", "Bearer " + student).contentType(JSON)
                        .content("{\"idempotencyKey\":\"http-pay-other\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(1010, code(again));

        // 已支付报名不可取消（1012），可退票
        String cancelPaid = body(mvc.perform(post("/api/registrations/" + regId + "/cancel")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isOk()).andReturn());
        assertEquals(1012, code(cancelPaid));
        mvc.perform(get("/api/registrations/" + regId).header("Authorization", "Bearer " + student))
                .andExpect(jsonPath("$.data.refundable").value(true))
                .andExpect(jsonPath("$.data.cancellable").value(false));

        // 退票成功，金额 39 元，名额回补
        mvc.perform(post("/api/registrations/" + regId + "/refund")
                        .header("Authorization", "Bearer " + student).contentType(JSON)
                        .content("{\"reason\":\"行程冲突\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.amount").value(39.0))
                .andExpect(jsonPath("$.data.status").value("REFUNDED"))
                .andExpect(jsonPath("$.data.refundNo").isNotEmpty());
        mvc.perform(get("/api/events/1"))
                .andExpect(jsonPath("$.data.sessions[0].ticketTypes[1].remainingQuota").value(20));
        // 重复退票 → 1011
        String refundAgain = body(mvc.perform(post("/api/registrations/" + regId + "/refund")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isOk()).andReturn());
        assertEquals(1011, code(refundAgain));
    }

    @Test
    void httpWaitlist_whenSoldOut_thenFulfilledAfterCancel() throws Exception {
        String admin = login("admin");
        // 将场次 5 票种 6 名额调为 1
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/organizer/ticket-types/6")
                        .header("Authorization", "Bearer " + login("organizer2")).contentType(JSON)
                        .content("{\"totalQuota\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.remainingQuota").value(1))
                .andExpect(jsonPath("$.data.totalQuota").value(1));
        String s6 = login("student1");
        String s8 = login("student3");
        String s9 = login("student4");
        String holder = body(mvc.perform(post("/api/registrations")
                        .header("Authorization", "Bearer " + s6).contentType(JSON)
                        .content("{\"sessionId\":5,\"ticketTypeId\":6,\"idempotencyKey\":\"wl-http-holder\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0)).andReturn());
        Number holderReg = JsonPath.read(holder, "$.data.registrationId");

        // 满额后直接报名 → 1001
        String soldOut = body(mvc.perform(post("/api/registrations")
                        .header("Authorization", "Bearer " + s8).contentType(JSON)
                        .content("{\"sessionId\":5,\"ticketTypeId\":6,\"idempotencyKey\":\"wl-http-full\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(1001, code(soldOut));

        // 加入候补
        String w1 = body(mvc.perform(post("/api/waitlist")
                        .header("Authorization", "Bearer " + s8).contentType(JSON)
                        .content("{\"sessionId\":5,\"ticketTypeId\":6}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.position").value(1))
                .andExpect(jsonPath("$.data.status").value("WAITING"))
                .andReturn());
        Number waitlistId = JsonPath.read(w1, "$.data.waitlistId");
        mvc.perform(post("/api/waitlist").header("Authorization", "Bearer " + s9).contentType(JSON)
                        .content("{\"sessionId\":5,\"ticketTypeId\":6}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.position").value(2));
        // 重复候补 → 1017
        String again = body(mvc.perform(post("/api/waitlist").header("Authorization", "Bearer " + s8).contentType(JSON)
                        .content("{\"sessionId\":5,\"ticketTypeId\":6}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(1017, code(again));

        // 持票人取消 → 名额释放并通知候补队首（站内通知）
        mvc.perform(post("/api/registrations/" + holderReg + "/cancel").header("Authorization", "Bearer " + s6))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
        mvc.perform(get("/api/notifications").param("unreadOnly", "true")
                        .header("Authorization", "Bearer " + s8))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[?(@.type=='WAITLIST_AVAILABLE')]").exists());

        // 候补者取消候补 → 报名联动取消
        mvc.perform(post("/api/waitlist/" + waitlistId + "/cancel").header("Authorization", "Bearer " + s8))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
        // 其他用户不能取消别人的候补（按不存在处理，返回 404）
        String notFound = body(mvc.perform(post("/api/waitlist/" + waitlistId + "/cancel")
                        .header("Authorization", "Bearer " + s9).contentType(JSON))
                .andExpect(status().isOk()).andReturn());
        assertEquals(404, code(notFound));

        // 管理员总览可用
        mvc.perform(get("/api/admin/overview").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.publishedEventCount").value(4));
    }

    // ------------------------------------------------------------------ 核验端

    @Test
    void verifierCheckin_qrAndManualTicket_duplicateReturns1006AndStatsReflect() throws Exception {
        String verifier = login("verifier1");
        mvc.perform(get("/api/verifier/sessions").header("Authorization", "Bearer " + verifier))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3));

        // 未分配场次（场次 2 属于 verifier2）→ 403
        String wrongVerifier = body(mvc.perform(post("/api/verifier/checkin")
                        .header("Authorization", "Bearer " + verifier).contentType(JSON)
                        .content("{\"sessionId\":2,\"ticketNo\":\"TK26121800000002\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(403, code(wrongVerifier));
        // 场次不匹配（票 2 属于场次 3，却在场次 1 核验）→ 1008
        String wrongSession = body(mvc.perform(post("/api/verifier/checkin")
                        .header("Authorization", "Bearer " + verifier).contentType(JSON)
                        .content("{\"sessionId\":1,\"ticketNo\":\"TK26121800000002\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(1008, code(wrongSession));
        // 伪造二维码 → 1007
        String forged = body(mvc.perform(post("/api/verifier/checkin")
                        .header("Authorization", "Bearer " + verifier).contentType(JSON)
                        .content("{\"sessionId\":1,\"qrContent\":\"CAMPUS-TICKET:TK26121800000001.forged\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(1007, code(forged));

        // 手动票号核验成功（种子票 2，场次 3）
        mvc.perform(post("/api/verifier/checkin").header("Authorization", "Bearer " + verifier).contentType(JSON)
                        .content("{\"sessionId\":3,\"ticketNo\":\"TK26121800000002\",\"deviceInfo\":\"gate-A\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.result").value("SUCCESS"))
                .andExpect(jsonPath("$.data.ticketNo").value("TK26121800000002"))
                .andExpect(jsonPath("$.data.eventTitle").value("Java 后端开发实战讲座"))
                .andExpect(jsonPath("$.data.checkedInAt").isNotEmpty());

        // 重复核验 → 1006，并携带首次核验时间，不覆盖记录
        String again = body(mvc.perform(post("/api/verifier/checkin")
                        .header("Authorization", "Bearer " + verifier).contentType(JSON)
                        .content("{\"sessionId\":3,\"ticketNo\":\"TK26121800000002\",\"deviceInfo\":\"gate-B\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(1006, code(again));
        assertNotNull(JsonPath.read(again, "$.data.firstCheckedInAt"));

        // 组织者视角统计：签到数 1（活动 2 归属 organizer1）
        mvc.perform(get("/api/organizer/events/2/stats").header("Authorization", "Bearer " + login("organizer1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.checkedInCount").value(1))
                .andExpect(jsonPath("$.data.confirmedCount").value(1));
    }

    // ------------------------------------------------------------------ 组织者端

    @Test
    void organizerEndpoints_ownershipMaskingAndCsvExport() throws Exception {
        String organizer = login("organizer1");
        mvc.perform(get("/api/organizer/events").header("Authorization", "Bearer " + organizer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3));
        // 非本人活动 → 403（活动 1 属于 organizer1，organizer2 无权查看）
        String notMine = body(mvc.perform(get("/api/organizer/events/1/stats")
                        .header("Authorization", "Bearer " + login("organizer2")))
                .andExpect(status().isOk()).andReturn());
        assertEquals(403, code(notMine));
        // 名单脱敏
        String list = body(mvc.perform(get("/api/organizer/events/2/registrations")
                        .header("Authorization", "Bearer " + organizer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andReturn());
        assertEquals(false, list.contains("20240002"));
        assertEquals(false, list.contains("13900000002"));

        // CSV 导出：BOM + 附件头 + 脱敏
        MvcResult csv = mvc.perform(get("/api/organizer/events/2/registrations/export")
                        .header("Authorization", "Bearer " + organizer))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"event-2-registrations.csv\""))
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn();
        String text = csv.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(text.contains("报名号") && text.contains("手机号(脱敏)"), text);
        assertTrue(text.contains("REG20261219000002"), text);
        assertTrue(text.contains("****"), text);
        assertEquals(false, text.contains("13900000002"));
        assertEquals(false, text.contains("20240002"));

        // 名额调整审计：修改票种 6（活动 3，属 organizer2）总名额 50 → 45 记录一条审计
        String organizer2 = login("organizer2");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/organizer/ticket-types/6")
                        .header("Authorization", "Bearer " + organizer2).contentType(JSON)
                        .content("{\"totalQuota\":45}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalQuota").value(45))
                .andExpect(jsonPath("$.data.remainingQuota").value(45));
        mvc.perform(get("/api/organizer/audits").header("Authorization", "Bearer " + organizer2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    // ------------------------------------------------------------------ 管理端

    @Test
    void adminReviewUserAndStaffManagement() throws Exception {
        String admin = login("admin");
        // 审核通过待审核活动 4 → 公开可见，组织者收到通知
        mvc.perform(post("/api/admin/events/4/review").header("Authorization", "Bearer " + admin).contentType(JSON)
                        .content("{\"approved\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"));
        mvc.perform(get("/api/events/4")).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.title").value("社团招新嘉年华"));
        // 非待审核状态再次审核 → 409
        String again = body(mvc.perform(post("/api/admin/events/4/review")
                        .header("Authorization", "Bearer " + admin).contentType(JSON)
                        .content("{\"approved\":false,\"reason\":\"x\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(409, code(again));

        // 创建核验员并分配场次；重复分配 → 409
        mvc.perform(post("/api/admin/users").header("Authorization", "Bearer " + admin).contentType(JSON)
                        .content("{\"username\":\"verifier3\",\"password\":\"123456\",\"role\":\"VERIFIER\",\"nickname\":\"核验员小张\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.role").value("VERIFIER"));
        // 用用户名在列表中定位新核验员 id
        String users = body(mvc.perform(get("/api/admin/users").param("role", "VERIFIER").param("size", "50")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        java.util.List<Number> ids = JsonPath.read(users, "$.data.records[?(@.username=='verifier3')].id");
        assertEquals(1, ids.size());
        long newVerifierId = ids.get(0).longValue();
        mvc.perform(post("/api/admin/staff-assignments").header("Authorization", "Bearer " + admin).contentType(JSON)
                        .content("{\"verifierId\":" + newVerifierId + ",\"sessionId\":4}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
        String dupAssign = body(mvc.perform(post("/api/admin/staff-assignments")
                        .header("Authorization", "Bearer " + admin).contentType(JSON)
                        .content("{\"verifierId\":" + newVerifierId + ",\"sessionId\":4}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(409, code(dupAssign));
        // 新核验员登录后能看到被分配的场次
        mvc.perform(get("/api/verifier/sessions").header("Authorization", "Bearer " + login("verifier3")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].sessionId").value(4));

        // 不能禁用自己 / 不能修改自己的管理员角色
        String disableSelf = body(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/admin/users/1/status").header("Authorization", "Bearer " + admin).contentType(JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(400, code(disableSelf));
        String demoteSelf = body(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/admin/users/1/role").header("Authorization", "Bearer " + admin).contentType(JSON)
                        .content("{\"role\":\"PARTICIPANT\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(400, code(demoteSelf));
        // 不能把普通用户设为 MANAGER 之类的非法角色
        String badRole = body(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/admin/users/8/role").header("Authorization", "Bearer " + admin).contentType(JSON)
                        .content("{\"role\":\"SUPERUSER\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(400, code(badRole));
    }

    // ------------------------------------------------------------------ 通知与 OpenAPI

    @Test
    void notifications_unreadCountAndMarkRead() throws Exception {
        String student1 = login("student1");
        mvc.perform(get("/api/notifications/unread-count").header("Authorization", "Bearer " + student1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(1));
        mvc.perform(post("/api/notifications/1/read").header("Authorization", "Bearer " + student1))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
        mvc.perform(get("/api/notifications/unread-count").header("Authorization", "Bearer " + student1))
                .andExpect(jsonPath("$.data.count").value(0));
        // 不能标记他人的通知
        String student3 = login("student3");
        mvc.perform(post("/api/notifications/2/read").header("Authorization", "Bearer " + student3))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(404));
        // 新报名产生 1 条未读通知，全部标记已读后未读归零
        String register = body(mvc.perform(post("/api/registrations")
                        .header("Authorization", "Bearer " + student3).contentType(JSON)
                        .content("{\"sessionId\":1,\"ticketTypeId\":1,\"idempotencyKey\":\"notify-1\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals(0, code(register));
        mvc.perform(get("/api/notifications/unread-count").header("Authorization", "Bearer " + student3))
                .andExpect(jsonPath("$.data.count").value(1));
        mvc.perform(post("/api/notifications/read-all").header("Authorization", "Bearer " + student3))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.updated").value(1));
        mvc.perform(get("/api/notifications/unread-count").header("Authorization", "Bearer " + student3))
                .andExpect(jsonPath("$.data.count").value(0));
    }

    @Test
    void openApiDocs_exposeGroupedEndpoints() throws Exception {
        String docs = body(mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn());
        assertTrue(docs.contains("/api/auth/login"), "缺少登录接口");
        assertTrue(docs.contains("/api/registrations"), "缺少报名接口");
        assertTrue(docs.contains("/api/agent/chat"), "缺少 AI 对话接口");
        assertTrue(docs.contains("/api/organizer/events/{id}/registrations/export"), "缺少导出接口");
        assertTrue(docs.contains("/api/admin/events/{id}/review"), "缺少审核接口");
        assertNotEquals("", docs);
    }
}
