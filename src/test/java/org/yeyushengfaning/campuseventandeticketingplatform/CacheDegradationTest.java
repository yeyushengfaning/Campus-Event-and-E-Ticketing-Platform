package org.yeyushengfaning.campuseventandeticketingplatform;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.context.ActiveProfiles;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.CacheFacade;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventDetailView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.service.EventService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.ScheduleService;
import org.yeyushengfaning.campuseventandeticketingplatform.support.DbReset;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 读缓存窄接缝测试：用会抛异常的 RedissonClient 与 StringRedisTemplate 替身模拟缓存层整体不可用，
 * 验证读路径降级直查数据库、写路径不受异常影响，以及 TTL 抖动落在配置区间。
 */
@SpringBootTest
@ActiveProfiles("test")
class CacheDegradationTest {

    @TestConfiguration
    static class FailingCacheConfig {

        @Bean
        @Primary
        RedissonClient failingRedissonClient() {
            RedissonClient client = Mockito.mock(RedissonClient.class);
            Mockito.when(client.getLock(Mockito.anyString())).thenThrow(new RuntimeException("redis down"));
            Mockito.when(client.getBloomFilter(Mockito.anyString())).thenThrow(new RuntimeException("redis down"));
            Mockito.when(client.getKeys()).thenThrow(new RuntimeException("redis down"));
            return client;
        }

        @SuppressWarnings("unchecked")
        @Bean
        @Primary
        StringRedisTemplate failingStringRedisTemplate() {
            StringRedisTemplate template = Mockito.mock(StringRedisTemplate.class);
            ValueOperations<String, String> ops = Mockito.mock(ValueOperations.class);
            Mockito.when(template.opsForValue()).thenReturn(ops);
            Mockito.when(ops.get(Mockito.anyString())).thenThrow(new RuntimeException("redis down"));
            Mockito.when(template.hasKey(Mockito.anyString())).thenThrow(new RuntimeException("redis down"));
            Mockito.when(template.delete(Mockito.anyString())).thenThrow(new RuntimeException("redis down"));
            Mockito.when(template.keys(Mockito.anyString())).thenThrow(new RuntimeException("redis down"));
            return template;
        }
    }

    @Autowired
    private EventService eventService;
    @Autowired
    private ScheduleService scheduleService;
    @Autowired
    private DbReset dbReset;

    @BeforeEach
    void setUp() {
        dbReset.reset();
    }

    @Test
    void redisFailure_degradesToDatabaseForDetailAndDictionaries() {
        EventDetailView detail = eventService.getPublishedDetail(1L);
        assertEquals("校园歌手大赛决赛", detail.title());
        assertEquals(2, detail.sessions().size());

        BizException hidden = assertThrows(BizException.class, () -> eventService.getPublishedDetail(4L));
        assertEquals(ErrorCode.EVENT_NOT_AVAILABLE, hidden.getErrorCode(),
                "缓存不可用时待审核活动仍应被数据库校验拦截");

        assertTrue(eventService.listPublishedCategories().contains("演出"));
        assertEquals(4, scheduleService.listVenues(true).size());
        assertEquals(4, scheduleService.listVenues(false).size());
    }

    @Test
    void redisFailure_doesNotBreakWritePaths() {
        EventDetailView updated = eventService.updateEvent(2L, 1L, new EventSaveRequest(
                "缓存降级时的更新", "演出", "音乐", "大学生活动中心主礼堂", null, "介绍", "须知"));
        assertEquals("缓存降级时的更新", updated.title());

        EventDetailView offline = eventService.offlineByOrganizer(2L, 1L);
        assertEquals("OFFLINE", offline.status());

        BizException ex = assertThrows(BizException.class, () -> eventService.getPublishedDetail(1L));
        assertEquals(ErrorCode.EVENT_NOT_AVAILABLE, ex.getErrorCode());
    }

    @Test
    void jitteredTtl_landsWithinConfiguredBounds() {
        Set<Long> detailSamples = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            long detailTtl = CacheFacade.jitteredTtlSeconds(600, 0.2);
            assertTrue(detailTtl >= 480 && detailTtl <= 720, "详情 TTL 越界: " + detailTtl);
            detailSamples.add(detailTtl);

            long negativeTtl = CacheFacade.jitteredTtlSeconds(45, 0.2);
            assertTrue(negativeTtl >= 36 && negativeTtl <= 54, "负缓存 TTL 越界: " + negativeTtl);

            long dictTtl = CacheFacade.jitteredTtlSeconds(300, 0.2);
            assertTrue(dictTtl >= 240 && dictTtl <= 360, "字典 TTL 越界: " + dictTtl);
        }
        assertTrue(detailSamples.size() > 1, "TTL 应带随机抖动而非固定值");
    }
}
