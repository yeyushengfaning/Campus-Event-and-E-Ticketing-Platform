package org.yeyushengfaning.campuseventandeticketingplatform.cache;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventMapper;

import java.util.List;

/**
 * 已发布活动布隆过滤器：挡掉不存在的活动 id（缓存穿透），只装已发布活动。
 * 任何 Redis / Redisson 异常都按「可能存在」处理并记录日志，不阻断正常访问。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventBloomFilter implements BloomMembership {

    private final RedissonClient redissonClient;
    private final CacheProperties cacheProperties;
    private final EventMapper eventMapper;

    @Override
    public boolean mightContain(long id) {
        try {
            // Redisson 布隆过滤器由数据键与 {name}:config 配置键组成，数据键缺失时不能做否定判断
            if (!dataKeyExists()) {
                return true;
            }
            RBloomFilter<Long> filter = redissonClient.getBloomFilter(cacheProperties.getBloomName());
            return filter.contains(id);
        } catch (Exception e) {
            log.warn("布隆过滤器查询失败，按可能存在处理: {}", e.getMessage());
            return true;
        }
    }

    @Override
    public void add(long id) {
        try {
            RBloomFilter<Long> filter = redissonClient.getBloomFilter(cacheProperties.getBloomName());
            if (!dataKeyExists() || !filter.isExists()) {
                // 布隆尚未初始化（首次部署 / Redis 重启清空）时不能只装入当前 id，否则会把其他已发布活动误判为不存在；
                // 先按数据库已发布集合全量装载，再加入本次 id。
                List<Long> publishedIds = eventMapper.selectPublishedIds();
                ensureInitialized(filter);
                if (publishedIds != null && !publishedIds.isEmpty()) {
                    filter.add(publishedIds);
                }
            }
            filter.add(id);
        } catch (Exception e) {
            log.warn("布隆过滤器加入失败 eventId={}: {}", id, e.getMessage());
        }
    }

    /**
     * 启动预热：布隆不存在时初始化并装载全部已发布活动 id；已存在时补齐遗漏的已发布活动 id。
     */
    public void warmup() {
        try {
            List<Long> ids = eventMapper.selectPublishedIds();
            RBloomFilter<Long> filter = redissonClient.getBloomFilter(cacheProperties.getBloomName());
            ensureInitialized(filter);
            if (ids != null && !ids.isEmpty()) {
                filter.add(ids);
            }
            log.info("活动布隆过滤器预热完成，已发布活动 {} 个", ids == null ? 0 : ids.size());
        } catch (Exception e) {
            log.warn("活动布隆过滤器预热失败（不影响启动）: {}", e.getMessage());
        }
    }

    /**
     * 全量重建：先用临时 key 填满已发布活动 id，再原子重命名覆盖主 key（同时重命名配置键），
     * 避免重建窗口误判正常活动不存在。
     */
    public void rebuild() {
        String tempName = null;
        try {
            List<Long> ids = eventMapper.selectPublishedIds();
            tempName = cacheProperties.getBloomName() + ":rebuilding:" + System.currentTimeMillis();
            RBloomFilter<Long> temp = redissonClient.getBloomFilter(tempName);
            temp.delete();
            temp.tryInit(cacheProperties.getBloomExpectedInsertions(), cacheProperties.getBloomFalseProbability());
            if (ids != null && !ids.isEmpty()) {
                temp.add(ids);
            }
            temp.rename(cacheProperties.getBloomName());
            log.info("活动布隆过滤器重建完成，已发布活动 {} 个", ids == null ? 0 : ids.size());
        } catch (Exception e) {
            if (tempName != null) {
                try {
                    redissonClient.getBloomFilter(tempName).delete();
                } catch (Exception ignored) {
                    // 清理临时 key 失败不影响主流程
                }
            }
            log.warn("活动布隆过滤器重建失败: {}", e.getMessage());
        }
    }

    /**
     * 数据键存在才是真正初始化完成；只有 {@code {name}:config} 残留时需清理后重新初始化。
     */
    private boolean dataKeyExists() {
        return redissonClient.getKeys().countExists(cacheProperties.getBloomName()) > 0;
    }

    private void ensureInitialized(RBloomFilter<Long> filter) {
        if (!dataKeyExists() || !filter.isExists()) {
            filter.delete();
            filter.tryInit(cacheProperties.getBloomExpectedInsertions(), cacheProperties.getBloomFalseProbability());
        }
    }
}
