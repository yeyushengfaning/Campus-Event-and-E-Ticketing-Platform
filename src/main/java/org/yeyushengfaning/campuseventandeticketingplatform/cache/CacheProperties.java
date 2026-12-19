package org.yeyushengfaning.campuseventandeticketingplatform.cache;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 读缓存相关配置：活动详情逻辑过期、物理 TTL、负缓存、字典缓存、TTL 抖动与布隆过滤器参数。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.cache")
public class CacheProperties {

    /** 活动详情逻辑过期时间（秒）：超过后返回旧值并触发异步重建 */
    private long detailLogicalExpireSeconds = 20;

    /** 活动详情物理 TTL（秒），作为兜底防止冷数据堆积 */
    private long detailTtlSeconds = 600;

    /** 活动详情负缓存 TTL（秒） */
    private long negativeTtlSeconds = 45;

    /** 活动分类 / 场地列表等小字典的缓存 TTL（秒） */
    private long dictTtlSeconds = 300;

    /** 所有缓存 TTL 的随机抖动比例（0.2 表示 ±20%） */
    private double ttlJitterRatio = 0.2;

    /** 已发布活动布隆过滤器名称 */
    private String bloomName = "campus:bloom:event:published";

    /** 布隆过滤器预估容量 */
    private long bloomExpectedInsertions = 10000;

    /** 布隆过滤器误判率 */
    private double bloomFalseProbability = 0.01;

    /** 布隆过滤器每日全量重建 Cron 表达式 */
    private String bloomRebuildCron = "0 0 3 * * ?";
}
