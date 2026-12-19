package org.yeyushengfaning.campuseventandeticketingplatform.cache;

import org.springframework.stereotype.Component;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventDetailView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.VenueView;
import tools.jackson.core.type.TypeReference;

import java.util.List;

/**
 * 集中定义三条读缓存规则：公开活动详情（逻辑过期 + 布隆 + 负缓存）、活动分类、场地列表（两种变体）。
 */
@Component
public class CacheRules {

    public final CacheRule<EventDetailView> eventDetail;
    public final CacheRule<List<String>> eventCategories;
    public final CacheRule<List<VenueView>> venuesActive;
    public final CacheRule<List<VenueView>> venuesAll;

    public CacheRules(CacheProperties properties, EventBloomFilter eventBloomFilter) {
        this.eventDetail = new CacheRule<>(
                "event-detail",
                CacheKeys::eventDetail,
                CacheKeys::eventDetailNeg,
                CacheKeys::eventDetailLock,
                true,
                properties.getDetailLogicalExpireSeconds(),
                properties.getDetailTtlSeconds(),
                properties.getNegativeTtlSeconds(),
                properties.getTtlJitterRatio(),
                new TypeReference<EventDetailView>() {
                },
                ErrorCode.EVENT_NOT_AVAILABLE,
                eventBloomFilter);

        this.eventCategories = new CacheRule<>(
                "dict-categories",
                key -> CacheKeys.DICT_CATEGORIES,
                null,
                null,
                false,
                0,
                properties.getDictTtlSeconds(),
                0,
                properties.getTtlJitterRatio(),
                new TypeReference<List<String>>() {
                },
                null,
                null);

        this.venuesActive = new CacheRule<>(
                "dict-venues-active",
                key -> CacheKeys.DICT_VENUES_ACTIVE,
                null,
                null,
                false,
                0,
                properties.getDictTtlSeconds(),
                0,
                properties.getTtlJitterRatio(),
                new TypeReference<List<VenueView>>() {
                },
                null,
                null);

        this.venuesAll = new CacheRule<>(
                "dict-venues-all",
                key -> CacheKeys.DICT_VENUES_ALL,
                null,
                null,
                false,
                0,
                properties.getDictTtlSeconds(),
                0,
                properties.getTtlJitterRatio(),
                new TypeReference<List<VenueView>>() {
                },
                null,
                null);
    }
}
