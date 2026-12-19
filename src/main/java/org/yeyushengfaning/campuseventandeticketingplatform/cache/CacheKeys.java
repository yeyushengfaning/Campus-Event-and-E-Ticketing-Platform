package org.yeyushengfaning.campuseventandeticketingplatform.cache;

/**
 * 读缓存键命名集中管理：正缓存、负缓存、重建锁、字典缓存与布隆过滤器。
 */
public final class CacheKeys {

    private CacheKeys() {
    }

    public static final String EVENT_DETAIL_PREFIX = "campus:cache:event:detail:";
    public static final String EVENT_DETAIL_NEG_PREFIX = "campus:cache:event:detail:neg:";
    public static final String EVENT_DETAIL_LOCK_PREFIX = "campus:lock:cache:event:detail:";

    public static final String DICT_CATEGORIES = "campus:cache:dict:categories";
    public static final String DICT_VENUES_ACTIVE = "campus:cache:dict:venues:true";
    public static final String DICT_VENUES_ALL = "campus:cache:dict:venues:false";

    public static String eventDetail(Object eventId) {
        return EVENT_DETAIL_PREFIX + eventId;
    }

    public static String eventDetailNeg(Object eventId) {
        return EVENT_DETAIL_NEG_PREFIX + eventId;
    }

    public static String eventDetailLock(Object eventId) {
        return EVENT_DETAIL_LOCK_PREFIX + eventId;
    }
}
