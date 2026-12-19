package org.yeyushengfaning.campuseventandeticketingplatform.support;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 测试数据重置：清空测试库所有业务表，重新执行 data.sql 种子数据，并清理 Redis 中的业务键。
 */
@Component
@RequiredArgsConstructor
public class DbReset {

    private static final String[] TABLES = {
            "agent_pending_actions", "agent_tool_logs", "agent_messages", "agent_conversations",
            "notifications", "waitlist_entries", "checkin_records", "refunds", "tickets",
            "payment_records", "orders", "registrations", "ticket_inventory_audits",
            "staff_assignments", "ticket_types", "event_sessions", "events", "venues",
            "organizer_profiles", "users"
    };

    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate redisTemplate;

    public synchronized void reset() {
        jdbcTemplate.execute("SET FOREIGN_KEY_CHECKS=0");
        for (String table : TABLES) {
            jdbcTemplate.execute("DELETE FROM " + table);
        }
        jdbcTemplate.execute("SET FOREIGN_KEY_CHECKS=1");
        String dataSql;
        try {
            dataSql = new ClassPathResource("db/data.sql").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读取测试种子数据失败", e);
        }
        for (String raw : dataSql.split(";")) {
            String cleaned = Arrays.stream(raw.split("\n"))
                    .filter(line -> !line.trim().startsWith("--"))
                    .collect(Collectors.joining("\n"))
                    .trim();
            if (!cleaned.isEmpty()) {
                jdbcTemplate.execute(cleaned);
            }
        }
        try {
            Set<String> keys = redisTemplate.keys("campus:*");
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
            // Redisson 布隆过滤器的配置键形如 {campus:xxx}:config，不在 campus:* 通配内
            Set<String> bloomConfigKeys = redisTemplate.keys("{campus:*}:config");
            if (bloomConfigKeys != null && !bloomConfigKeys.isEmpty()) {
                redisTemplate.delete(bloomConfigKeys);
            }
        } catch (Exception ignored) {
            // Redis 清理失败不影响数据库断言
        }
    }
}
