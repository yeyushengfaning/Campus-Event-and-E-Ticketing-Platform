package org.yeyushengfaning.campuseventandeticketingplatform.cache;

import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 读缓存统一门面：正缓存 → 负缓存 → 布隆守卫 → 互斥回源双检 → 逻辑过期异步单飞重建。
 * 任何 Redis / Redisson 异常都降级为直接查数据库；业务代码只调用本门面，不感知缓存实现细节。
 */
@Slf4j
@Component
public class CacheFacade {

    private static final long LOCK_LEASE_SECONDS = 10L;
    private static final long[] RETRY_WAIT_MILLIS = {50L, 100L};
    private static final String NEGATIVE_VALUE = "1";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final RedissonClient redissonClient;
    private final ExecutorService cacheRebuildExecutor;

    public CacheFacade(StringRedisTemplate redisTemplate,
                       ObjectMapper objectMapper,
                       RedissonClient redissonClient,
                       @Qualifier("cacheRebuildExecutor") ExecutorService cacheRebuildExecutor) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.redissonClient = redissonClient;
        this.cacheRebuildExecutor = cacheRebuildExecutor;
    }

    /**
     * 读缓存，未命中或逻辑过期时按规则回源并写入缓存；缓存不可用时直接查数据库。
     */
    public <T> T getOrLoad(CacheRule<T> rule, Object key, Supplier<T> loader) {
        try {
            return loadThroughCache(rule, key, loader);
        } catch (CacheUnavailableException e) {
            log.warn("缓存不可用，降级直查数据库 rule={} key={}: {}", rule.name(), key, rootMessage(e));
            return loader.get();
        }
    }

    /**
     * 删除正缓存与负缓存（立即执行）。
     */
    public <T> void evict(CacheRule<T> rule, Object key) {
        try {
            String posKey = rule.positiveKey().apply(key);
            deleteKeyBestEffort(posKey, rule.name());
            if (rule.negativeKey() != null) {
                deleteKeyBestEffort(rule.negativeKey().apply(key), rule.name());
            }
        } catch (Exception e) {
            log.warn("删除缓存失败 rule={} key={}: {}", rule.name(), key, e.getMessage());
        }
    }

    /**
     * 在当前事务提交后删除正缓存与负缓存；无事务时立即执行。
     */
    public <T> void evictAfterCommit(CacheRule<T> rule, Object key) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evict(rule, key);
                }
            });
        } else {
            evict(rule, key);
        }
    }

    /**
     * 将 id 加入规则声明的布隆过滤器（发布 / 审核通过时调用）。
     */
    public <T> void addToBloom(CacheRule<T> rule, Long id) {
        if (rule.bloom() == null || id == null) {
            return;
        }
        try {
            rule.bloom().add(id);
        } catch (Exception e) {
            log.warn("加入布隆过滤器失败 rule={} id={}: {}", rule.name(), id, e.getMessage());
        }
    }

    // ------------------------------------------------------------------ 内部实现

    private <T> T loadThroughCache(CacheRule<T> rule, Object key, Supplier<T> loader) {
        String posKey = rule.positiveKey().apply(key);
        String negKey = rule.negativeKey() == null ? null : rule.negativeKey().apply(key);
        String lockKey = rule.lockKey() == null ? null : rule.lockKey().apply(key);

        CachedEntry<T> cached = readPositiveOrFail(rule, posKey);
        if (cached != null) {
            if (!isLogicallyExpired(rule, cached)) {
                return cached.payload();
            }
            // 逻辑过期：立即返回旧值，由抢到重建权的任务异步刷新
            submitAsyncRebuild(rule, key, posKey, negKey, lockKey, loader);
            return cached.payload();
        }

        if (rule.negativeCacheEnabled() && hasKeyOrFail(negKey)) {
            throw new BizException(rule.negativeErrorCode());
        }

        assertMaybePublished(rule, key);

        if (lockKey == null) {
            // 小字典普通 cache-aside：未命中直接回源并回填
            return loadAndFill(rule, posKey, negKey, loader);
        }

        RLock lock = acquireLockOrFail(lockKey);
        if (lock == null) {
            // 未抢到互斥锁：短暂等待并重读缓存，仍无则直接查库兜底
            for (long waitMillis : RETRY_WAIT_MILLIS) {
                sleepQuietly(waitMillis);
                CachedEntry<T> again = readPositiveOrFail(rule, posKey);
                if (again != null) {
                    return again.payload();
                }
                if (rule.negativeCacheEnabled() && hasKeyOrFail(negKey)) {
                    throw new BizException(rule.negativeErrorCode());
                }
            }
            return loader.get();
        }

        try {
            CachedEntry<T> again = readPositiveOrFail(rule, posKey);
            if (again != null && !isLogicallyExpired(rule, again)) {
                return again.payload();
            }
            if (rule.negativeCacheEnabled() && hasKeyOrFail(negKey)) {
                throw new BizException(rule.negativeErrorCode());
            }
            return loadAndFill(rule, posKey, negKey, loader);
        } finally {
            releaseLock(lock);
        }
    }

    /**
     * 布隆守卫：仅在正缓存、负缓存都未命中时调用，回答“这个 id 是否可能是一个已发布活动”。
     * 判定异常时按“可能存在”放行，由数据库与负缓存兜底。
     */
    private <T> void assertMaybePublished(CacheRule<T> rule, Object key) {
        if (rule.bloom() == null || !(key instanceof Number number)) {
            return;
        }
        boolean maybeExists;
        try {
            maybeExists = rule.bloom().mightContain(number.longValue());
        } catch (Exception e) {
            log.warn("布隆过滤器判定异常，按可能存在处理: {}", e.getMessage());
            maybeExists = true;
        }
        if (!maybeExists) {
            throw new BizException(rule.negativeErrorCode());
        }
    }

    private <T> T loadAndFill(CacheRule<T> rule, String posKey, String negKey, Supplier<T> loader) {
        T value;
        try {
            value = loader.get();
        } catch (BizException e) {
            if (rule.negativeCacheEnabled() && e.getErrorCode() == rule.negativeErrorCode()) {
                writeNegativeBestEffort(rule, negKey);
            }
            throw e;
        }
        writePositiveBestEffort(rule, posKey, value);
        return value;
    }

    private <T> CachedEntry<T> readPositiveOrFail(CacheRule<T> rule, String posKey) {
        String raw;
        try {
            raw = redisTemplate.opsForValue().get(posKey);
        } catch (Exception e) {
            throw new CacheUnavailableException(e);
        }
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        int separator = raw.indexOf('\n');
        if (separator <= 0) {
            log.warn("缓存值格式异常，视为未命中 rule={} key={}", rule.name(), posKey);
            return null;
        }
        try {
            long logicalExpireAt = Long.parseLong(raw.substring(0, separator));
            T payload = objectMapper.readValue(raw.substring(separator + 1), rule.type());
            return new CachedEntry<>(logicalExpireAt, payload);
        } catch (Exception e) {
            log.warn("缓存值解析失败，视为未命中 rule={} key={}: {}", rule.name(), posKey, e.getMessage());
            return null;
        }
    }

    private <T> void writePositiveBestEffort(CacheRule<T> rule, String posKey, T value) {
        try {
            long expireAt = rule.logicalExpire()
                    ? System.currentTimeMillis() + rule.logicalExpireSeconds() * 1000L
                    : Long.MAX_VALUE;
            String raw = expireAt + "\n" + objectMapper.writeValueAsString(value);
            long ttlSeconds = jitteredTtlSeconds(rule.physicalTtlSeconds(), rule.jitterRatio());
            redisTemplate.opsForValue().set(posKey, raw, Duration.ofSeconds(ttlSeconds));
        } catch (Exception e) {
            log.warn("写入正缓存失败 rule={} key={}: {}", rule.name(), posKey, e.getMessage());
        }
    }

    private <T> void writeNegativeBestEffort(CacheRule<T> rule, String negKey) {
        if (!rule.negativeCacheEnabled()) {
            return;
        }
        try {
            long ttlSeconds = jitteredTtlSeconds(rule.negativeTtlSeconds(), rule.jitterRatio());
            redisTemplate.opsForValue().set(negKey, NEGATIVE_VALUE, Duration.ofSeconds(ttlSeconds));
        } catch (Exception e) {
            log.warn("写入负缓存失败 rule={} key={}: {}", rule.name(), negKey, e.getMessage());
        }
    }

    private <T> void submitAsyncRebuild(CacheRule<T> rule, Object key, String posKey, String negKey,
                                        String lockKey, Supplier<T> loader) {
        if (lockKey == null) {
            return;
        }
        try {
            cacheRebuildExecutor.execute(() -> rebuildAsync(rule, posKey, negKey, lockKey, loader));
        } catch (RejectedExecutionException e) {
            log.warn("缓存重建队列已满，跳过本次异步重建 rule={} key={}", rule.name(), key);
        } catch (Exception e) {
            log.warn("提交异步重建失败 rule={} key={}: {}", rule.name(), key, e.getMessage());
        }
    }

    private <T> void rebuildAsync(CacheRule<T> rule, String posKey, String negKey,
                                  String lockKey, Supplier<T> loader) {
        RLock lock;
        try {
            lock = acquireLockOrFail(lockKey);
        } catch (Exception e) {
            log.warn("异步重建获取锁失败 rule={} key={}: {}", rule.name(), posKey, rootMessage(e));
            return;
        }
        if (lock == null) {
            return;
        }
        try {
            CachedEntry<T> current = readPositiveOrFail(rule, posKey);
            if (current != null && !isLogicallyExpired(rule, current)) {
                return;
            }
            try {
                T fresh = loader.get();
                writePositiveBestEffort(rule, posKey, fresh);
                deleteKeyBestEffort(negKey, rule.name());
            } catch (BizException e) {
                if (rule.negativeCacheEnabled() && e.getErrorCode() == rule.negativeErrorCode()) {
                    deleteKeyBestEffort(posKey, rule.name());
                    writeNegativeBestEffort(rule, negKey);
                } else {
                    log.warn("异步重建加载失败 rule={} key={}: {}", rule.name(), posKey, e.getMessage());
                }
            } catch (Exception e) {
                log.warn("异步重建加载失败 rule={} key={}: {}", rule.name(), posKey, e.getMessage());
            }
        } catch (Exception e) {
            log.warn("异步重建异常 rule={} key={}: {}", rule.name(), posKey, rootMessage(e));
        } finally {
            releaseLock(lock);
        }
    }

    private boolean hasKeyOrFail(String key) {
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(key));
        } catch (Exception e) {
            throw new CacheUnavailableException(e);
        }
    }

    private RLock acquireLockOrFail(String lockKey) {
        try {
            RLock lock = redissonClient.getLock(lockKey);
            if (lock.tryLock(0, LOCK_LEASE_SECONDS, TimeUnit.SECONDS)) {
                return lock;
            }
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            throw new CacheUnavailableException(e);
        }
    }

    private void releaseLock(RLock lock) {
        if (lock == null) {
            return;
        }
        try {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        } catch (Exception e) {
            log.warn("释放缓存重建锁失败: {}", e.getMessage());
        }
    }

    private void deleteKeyBestEffort(String key, String ruleName) {
        if (key == null) {
            return;
        }
        try {
            redisTemplate.delete(key);
        } catch (Exception e) {
            log.warn("删除缓存键失败 rule={} key={}: {}", ruleName, key, e.getMessage());
        }
    }

    private <T> boolean isLogicallyExpired(CacheRule<T> rule, CachedEntry<T> entry) {
        return rule.logicalExpire() && entry.logicalExpireAt() <= System.currentTimeMillis();
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String rootMessage(Throwable e) {
        Throwable cur = e;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return cur.getMessage() == null ? cur.getClass().getSimpleName() : cur.getMessage();
    }

    /**
     * 基础 TTL 按比例随机抖动，避免多个缓存键集中过期。
     */
    public static long jitteredTtlSeconds(long baseSeconds, double jitterRatio) {
        if (baseSeconds <= 0) {
            return 1L;
        }
        if (jitterRatio <= 0) {
            return baseSeconds;
        }
        long delta = Math.round(baseSeconds * jitterRatio);
        long min = Math.max(1L, baseSeconds - delta);
        long max = baseSeconds + delta;
        if (min == max) {
            return min;
        }
        return ThreadLocalRandom.current().nextLong(min, max + 1);
    }

    private record CachedEntry<T>(long logicalExpireAt, T payload) {
    }

    private static class CacheUnavailableException extends RuntimeException {
        CacheUnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
