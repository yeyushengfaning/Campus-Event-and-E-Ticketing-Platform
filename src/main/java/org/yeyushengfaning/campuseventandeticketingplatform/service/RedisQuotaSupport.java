package org.yeyushengfaning.campuseventandeticketingplatform.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 名额相关的 Redis 支持：余票缓存、Lua 原子预扣/释放、用户级分布式锁。
 * Redis 只做预检、缓存与并发控制增强，数据库事务内的条件更新才是最终真相。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisQuotaSupport {

    private static final String QUOTA_KEY_PREFIX = "campus:quota:tt:";
    private static final String LOCK_KEY_PREFIX = "campus:lock:reg:user:";
    private static final Duration QUOTA_TTL = Duration.ofMinutes(10);

    /**
     * KEYS[1] = 余票缓存键。
     * 返回值：1 表示预扣成功；0 表示缓存余票为 0；-1 表示缓存不存在（跳过预扣，由数据库兜底）。
     */
    private static final DefaultRedisScript<Long> RESERVE_SCRIPT = new DefaultRedisScript<>(
            "local v = redis.call('GET', KEYS[1])\n" +
                    "if not v then return -1 end\n" +
                    "v = tonumber(v)\n" +
                    "if v <= 0 then return 0 end\n" +
                    "redis.call('DECR', KEYS[1])\n" +
                    "return 1",
            Long.class);

    /**
     * 释放预扣：缓存存在时才 INCR，保留原 TTL。
     */
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('EXISTS', KEYS[1]) == 1 then\n" +
                    "  local ttl = redis.call('TTL', KEYS[1])\n" +
                    "  redis.call('INCR', KEYS[1])\n" +
                    "  if ttl > 0 then redis.call('EXPIRE', KEYS[1], ttl) end\n" +
                    "  return 1\n" +
                    "end\n" +
                    "return 0",
            Long.class);

    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then\n" +
                    "  return redis.call('DEL', KEYS[1])\n" +
                    "end\n" +
                    "return 0",
            Long.class);

    private final StringRedisTemplate redisTemplate;

    public static String quotaKey(Long ticketTypeId) {
        return QUOTA_KEY_PREFIX + ticketTypeId;
    }

    /**
     * 尝试预扣一个名额。返回 true 表示可以继续进入数据库事务；返回 false 表示缓存判定已无余票。
     */
    public boolean tryReserve(Long ticketTypeId) {
        try {
            Long result = redisTemplate.execute(RESERVE_SCRIPT, List.of(quotaKey(ticketTypeId)));
            if (result == null) {
                return true;
            }
            if (result == 0L) {
                return false;
            }
            return true;
        } catch (Exception e) {
            // Redis 不可用时降级为纯数据库条件更新，不阻塞主流程
            log.warn("Redis 预扣失败，降级为数据库兜底: {}", e.getMessage());
            return true;
        }
    }

    /**
     * 释放预扣（仅在真正向 Redis 预扣过之后调用，否则缓存不存在时脚本为空操作）。
     */
    public void releaseReserve(Long ticketTypeId) {
        try {
            redisTemplate.execute(RELEASE_SCRIPT, List.of(quotaKey(ticketTypeId)));
        } catch (Exception e) {
            log.warn("Redis 释放预扣失败: {}", e.getMessage());
        }
    }

    /**
     * 用数据库真实余票回写缓存。
     */
    public void syncQuota(Long ticketTypeId, int remainingQuota) {
        try {
            redisTemplate.opsForValue().set(quotaKey(ticketTypeId), String.valueOf(Math.max(remainingQuota, 0)), QUOTA_TTL);
        } catch (Exception e) {
            log.warn("Redis 回写余票缓存失败: {}", e.getMessage());
        }
    }

    public Integer cachedQuota(Long ticketTypeId) {
        try {
            String v = redisTemplate.opsForValue().get(quotaKey(ticketTypeId));
            return v == null ? null : Integer.parseInt(v);
        } catch (Exception e) {
            return null;
        }
    }

    public void evictQuota(Long ticketTypeId) {
        try {
            redisTemplate.delete(quotaKey(ticketTypeId));
        } catch (Exception e) {
            log.warn("Redis 清理余票缓存失败: {}", e.getMessage());
        }
    }

    /**
     * 获取用户级报名锁，避免同一用户并发重复提交绕过业务校验。获取失败抛 409。
     */
    public LockHandle lockUser(Long userId, long ttlMillis) {
        String key = LOCK_KEY_PREFIX + userId;
        String token = UUID.randomUUID().toString();
        long deadline = System.currentTimeMillis() + 3000;
        while (true) {
            try {
                Boolean ok = redisTemplate.opsForValue().setIfAbsent(key, token, ttlMillis, TimeUnit.MILLISECONDS);
                if (Boolean.TRUE.equals(ok)) {
                    return new LockHandle(key, token);
                }
            } catch (Exception e) {
                // Redis 不可用时不加锁，依赖数据库唯一约束与条件更新
                log.warn("Redis 分布式锁不可用，降级继续: {}", e.getMessage());
                return new LockHandle(null, token);
            }
            if (System.currentTimeMillis() >= deadline) {
                throw new BizException(ErrorCode.CONFLICT, "操作过于频繁，请稍后重试");
            }
            try {
                Thread.sleep(40);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new BizException(ErrorCode.CONFLICT, "操作被中断，请重试");
            }
        }
    }

    public void unlock(LockHandle handle) {
        if (handle == null || handle.key() == null) {
            return;
        }
        try {
            redisTemplate.execute(UNLOCK_SCRIPT, List.of(handle.key()), handle.token());
        } catch (Exception e) {
            log.warn("Redis 释放锁失败: {}", e.getMessage());
        }
    }

    public record LockHandle(String key, String token) {
    }
}
