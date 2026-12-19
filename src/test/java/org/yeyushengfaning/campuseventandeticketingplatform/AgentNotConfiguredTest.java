package org.yeyushengfaning.campuseventandeticketingplatform;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.yeyushengfaning.campuseventandeticketingplatform.support.DbReset;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 未配置 AI Key 时的 SSE 行为：返回 text/event-stream，error 事件携带 1100，随后 done(success=false)，
 * 且不创建空会话、不写任何消息。
 */
@SpringBootTest(properties = {"app.ai.api-key="})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AgentNotConfiguredTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DbReset dbReset;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        dbReset.reset();
    }

    private String login() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"student3\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(body, "$.data.token").toString();
    }

    @Test
    void chat_withoutAiKey_emitsError1100ThenDoneFalse() throws Exception {
        String token = login();
        MvcResult started = mvc.perform(post("/api/agent/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content("{\"message\":\"推荐一个 Java 活动\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();
        // 等待异步 Flux 写完
        MvcResult result;
        try {
            result = mvc.perform(asyncDispatch(started)).andExpect(status().isOk()).andReturn();
        } catch (Exception e) {
            result = started;
        }
        String contentType = started.getResponse().getContentType();
        assertTrue(contentType != null && contentType.startsWith(MediaType.TEXT_EVENT_STREAM_VALUE),
                "SSE 响应 Content-Type 应为 text/event-stream，实际：" + contentType);
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        if (body.isBlank()) {
            body = started.getResponse().getContentAsString(StandardCharsets.UTF_8);
        }
        assertTrue(body.contains("event:error"), "缺少 error 事件：" + body);
        assertTrue(body.contains("\"code\":1100"), "error 事件应携带 1100：" + body);
        assertTrue(body.contains("DEEPSEEK_API_KEY"), "应提示缺少 DEEPSEEK_API_KEY：" + body);
        assertTrue(body.contains("event:done"), "缺少 done 事件：" + body);
        assertTrue(body.contains("\"success\":false"), "done 事件 success 应为 false：" + body);
        assertFalse(body.contains("event:token"), "未配置时不应产生 token 事件");
        // 未创建空会话与消息
        assertEquals(0, count("SELECT COUNT(*) FROM agent_conversations"));
        assertEquals(0, count("SELECT COUNT(*) FROM agent_messages"));
    }

    @Test
    void chat_withBlankMessage_returnsValidationErrorBeforeSse() throws Exception {
        String token = login();
        mvc.perform(post("/api/agent/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"   \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
    }

    private long count(String sql) {
        Long v = jdbc.queryForObject(sql, Long.class);
        return v == null ? 0 : v;
    }
}
