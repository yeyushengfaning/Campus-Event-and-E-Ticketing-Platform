package org.yeyushengfaning.campuseventandeticketingplatform.cache;

import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import tools.jackson.core.type.TypeReference;

import java.util.function.Function;

/**
 * 一条缓存的声明式规则：键生成方式、过期策略、值类型、可负缓存的错误码与可选布隆过滤器。
 *
 * @param <T> 缓存值类型
 */
public record CacheRule<T>(
        String name,
        Function<Object, String> positiveKey,
        Function<Object, String> negativeKey,
        Function<Object, String> lockKey,
        boolean logicalExpire,
        long logicalExpireSeconds,
        long physicalTtlSeconds,
        long negativeTtlSeconds,
        double jitterRatio,
        TypeReference<T> type,
        ErrorCode negativeErrorCode,
        BloomMembership bloom
) {

    public boolean negativeCacheEnabled() {
        return negativeKey != null && negativeErrorCode != null;
    }
}
