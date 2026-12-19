package org.yeyushengfaning.campuseventandeticketingplatform;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.CacheFacade;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.CacheKeys;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.CacheRules;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.EventBloomFilter;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.ReviewRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventDetailView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.SessionSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.SessionView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeUpdateRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.VenueSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.VenueView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegisterRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.service.EventService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.RegistrationService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.ScheduleService;
import org.yeyushengfaning.campuseventandeticketingplatform.support.DbReset;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 读缓存主接缝集成测试（真实 MySQL + Redis，直调 Service 层读写方法）：
 * 布隆穿透拦截、详情缓存命中与写后失效、字典缓存、负缓存、逻辑过期异步重建、并发未命中、布隆重建，
 * 以及报名/余量路径不触碰详情缓存。
 *
 * <p>种子：活动 1(PUBLISHED, organizer 2) 场次 1/2；活动 4(PENDING_REVIEW, organizer 3)；用户 8 未报名。</p>
 */
@SpringBootTest
@ActiveProfiles("test")
class CacheIntegrationTest {

    @Autowired
    private EventService eventService;
    @Autowired
    private ScheduleService scheduleService;
    @Autowired
    private RegistrationService registrationService;
    @Autowired
    private EventBloomFilter eventBloomFilter;
    @Autowired
    private CacheFacade cacheFacade;
    @Autowired
    private CacheRules cacheRules;
    @Autowired
    private DbReset dbReset;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        dbReset.reset();
    }

    // ------------------------------------------------------------------ 穿透防护

    @Test
    void bloomWarmup_onlyContainsPublishedIds_andShortCircuitsForgedId() {
        eventBloomFilter.warmup();

        assertTrue(eventBloomFilter.mightContain(1L));
        assertTrue(eventBloomFilter.mightContain(2L));
        assertTrue(eventBloomFilter.mightContain(3L));
        assertTrue(eventBloomFilter.mightContain(5L));
        assertFalse(eventBloomFilter.mightContain(4L), "待审核活动不应进入已发布布隆过滤器");
        assertFalse(eventBloomFilter.mightContain(999999L));

        BizException ex = assertThrows(BizException.class, () -> eventService.getPublishedDetail(999999L));
        assertEquals(ErrorCode.EVENT_NOT_AVAILABLE, ex.getErrorCode());
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(999999L))), "伪造 id 不应写正缓存");
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetailNeg(999999L))), "伪造 id 不应写负缓存");
    }

    @Test
    void bloomRebuild_reflectsPublishedSetChange() {
        eventBloomFilter.warmup();
        assertTrue(eventBloomFilter.mightContain(2L));
        assertFalse(eventBloomFilter.mightContain(4L));

        // 直接改库：活动 2 下架、活动 4 发布，再执行全量重建
        jdbc.update("UPDATE events SET status = 'OFFLINE' WHERE id = 2");
        jdbc.update("UPDATE events SET status = 'PUBLISHED' WHERE id = 4");
        eventBloomFilter.rebuild();

        assertFalse(eventBloomFilter.mightContain(2L), "重建后已下架活动应被移除");
        assertTrue(eventBloomFilter.mightContain(4L), "重建后已发布活动应在集合内");
        assertTrue(eventBloomFilter.mightContain(1L));
        assertFalse(eventBloomFilter.mightContain(999999L));

        // 新发布活动通过 add 即时加入
        eventBloomFilter.add(6L);
        assertTrue(eventBloomFilter.mightContain(6L));
    }

    @Test
    void positiveCacheHit_isServedEvenWhenBloomNoLongerContainsId() {
        assertEquals("校园歌手大赛决赛", eventService.getPublishedDetail(1L).title());
        String key = CacheKeys.eventDetail(1L);
        assertTrue(Boolean.TRUE.equals(redis.hasKey(key)));

        // 直接改库把活动 1 下架并重建布隆（绕过 Service 的缓存失效），此时布隆已不再包含 1
        jdbc.update("UPDATE events SET status = 'OFFLINE' WHERE id = 1");
        eventBloomFilter.rebuild();
        assertFalse(eventBloomFilter.mightContain(1L), "重建后已下架活动应被移出布隆");

        // 正缓存命中优先于布隆判断：布隆只守未命中回源路径，漏加/为空不误伤有效缓存
        assertEquals("校园歌手大赛决赛", eventService.getPublishedDetail(1L).title(),
                "正缓存命中不应被布隆拦截");

        // 未命中的伪造 id 仍由布隆拦截，且不产生正/负缓存
        BizException ex = assertThrows(BizException.class, () -> eventService.getPublishedDetail(999999L));
        assertEquals(ErrorCode.EVENT_NOT_AVAILABLE, ex.getErrorCode());
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(999999L))), "伪造 id 不应写正缓存");
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetailNeg(999999L))), "伪造 id 不应写负缓存");
    }

    @Test
    void logicExpiry_negativeCache_hidesPendingEventUntilEvicted() {
        BizException ex = assertThrows(BizException.class, () -> eventService.getPublishedDetail(4L));
        assertEquals(ErrorCode.EVENT_NOT_AVAILABLE, ex.getErrorCode());
        String negKey = CacheKeys.eventDetailNeg(4L);
        assertTrue(Boolean.TRUE.equals(redis.hasKey(negKey)));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(4L))));
        long negTtl = redis.getExpire(negKey);
        assertTrue(negTtl >= 36 && negTtl <= 54, "负缓存 TTL 应在 45s ±20% 区间: " + negTtl);

        // 直接改库为已发布但负缓存未失效：仍返回 1013 且不产生正缓存
        jdbc.update("UPDATE events SET status = 'PUBLISHED' WHERE id = 4");
        BizException hiddenEx = assertThrows(BizException.class, () -> eventService.getPublishedDetail(4L));
        assertEquals(ErrorCode.EVENT_NOT_AVAILABLE, hiddenEx.getErrorCode());
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(4L))));

        // 删除负缓存后恢复可见
        redis.delete(negKey);
        EventDetailView visible = eventService.getPublishedDetail(4L);
        assertEquals("社团招新嘉年华", visible.title());
        assertTrue(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(4L))));
    }

    // ------------------------------------------------------------------ 详情缓存命中与写后失效

    @Test
    void detailCache_servesCachedValueUntilEvicted() {
        EventDetailView first = eventService.getPublishedDetail(1L);
        assertEquals("校园歌手大赛决赛", first.title());
        String key = CacheKeys.eventDetail(1L);
        assertTrue(Boolean.TRUE.equals(redis.hasKey(key)));
        long ttl = redis.getExpire(key);
        assertTrue(ttl >= 480 && ttl <= 720, "详情物理 TTL 应在 10min ±20% 区间: " + ttl);

        jdbc.update("UPDATE events SET title = ? WHERE id = 1", "直接改库后的标题");
        EventDetailView cached = eventService.getPublishedDetail(1L);
        assertEquals("校园歌手大赛决赛", cached.title(), "未失效前应命中缓存");

        redis.delete(key);
        EventDetailView refreshed = eventService.getPublishedDetail(1L);
        assertEquals("直接改库后的标题", refreshed.title());
    }

    @Test
    void organizerUpdateAndOffline_evictDetailAndCategoryCaches() {
        eventService.getPublishedDetail(1L);
        eventService.listPublishedCategories();
        assertTrue(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_CATEGORIES)));

        EventDetailView updated = eventService.updateEvent(2L, 1L, new EventSaveRequest(
                "更新后的歌手大赛", "文艺新分类", "音乐,演出", "大学生活动中心主礼堂", null, "新的介绍", "新的须知"));
        assertEquals("更新后的歌手大赛", updated.title());
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(1L))), "编辑活动后详情缓存应删除");
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_CATEGORIES)), "编辑活动后分类缓存应删除");
        assertEquals("更新后的歌手大赛", eventService.getPublishedDetail(1L).title());
        assertTrue(eventService.listPublishedCategories().contains("文艺新分类"));

        eventService.offlineByOrganizer(2L, 1L);
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(1L))));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_CATEGORIES)));
        BizException ex = assertThrows(BizException.class, () -> eventService.getPublishedDetail(1L));
        assertEquals(ErrorCode.EVENT_NOT_AVAILABLE, ex.getErrorCode());
    }

    @Test
    void categoryDictionary_cacheHitAndEvictOnEventWrite() {
        List<String> initial = eventService.listPublishedCategories();
        assertTrue(initial.contains("演出"));
        assertTrue(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_CATEGORIES)));

        jdbc.update("UPDATE events SET category = '新分类X' WHERE id = 1");
        assertFalse(eventService.listPublishedCategories().contains("新分类X"), "未失效前分类字典应命中缓存");

        eventService.updateEvent(2L, 2L, new EventSaveRequest(
                "Java 后端开发实战讲座（更新）", "讲座", "Java,后端", "学术报告厅", null, "介绍", "须知"));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_CATEGORIES)));
        List<String> refreshed = eventService.listPublishedCategories();
        assertTrue(refreshed.contains("新分类X"));
        assertTrue(refreshed.contains("讲座"));
    }

    @Test
    void adminReviewApprove_evictsNegativeCache_addsBloom_andAdminOfflineEvicts() {
        assertThrows(BizException.class, () -> eventService.getPublishedDetail(4L));
        String negKey = CacheKeys.eventDetailNeg(4L);
        assertTrue(Boolean.TRUE.equals(redis.hasKey(negKey)));
        eventService.listPublishedCategories();
        assertTrue(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_CATEGORIES)));

        EventDetailView approved = eventService.review(1L, 4L, new ReviewRequest(true, null));
        assertEquals("PUBLISHED", approved.status());
        assertFalse(Boolean.TRUE.equals(redis.hasKey(negKey)), "审核通过应清掉负缓存");
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(4L))));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_CATEGORIES)), "发布新分类后分类缓存应失效");
        assertTrue(eventBloomFilter.mightContain(4L), "审核通过后活动应加入布隆过滤器");
        assertTrue(eventBloomFilter.mightContain(1L), "布隆未初始化时加入新活动不能把其他已发布活动误判为不存在");
        assertEquals("社团招新嘉年华", eventService.getPublishedDetail(4L).title());
        assertTrue(eventService.listPublishedCategories().contains("社团"));

        eventService.getPublishedDetail(1L);
        eventService.listPublishedCategories();
        eventService.offlineByAdmin(1L);
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(1L))));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_CATEGORIES)));
        BizException offlineEx = assertThrows(BizException.class, () -> eventService.getPublishedDetail(1L));
        assertEquals(ErrorCode.EVENT_NOT_AVAILABLE, offlineEx.getErrorCode());
    }

    @Test
    void adminReviewReject_evictsNegativeCacheAndKeepsDetailHidden() {
        assertThrows(BizException.class, () -> eventService.getPublishedDetail(4L));
        assertTrue(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetailNeg(4L))));

        EventDetailView rejected = eventService.review(1L, 4L, new ReviewRequest(false, "资料不完整"));
        assertEquals("REJECTED", rejected.status());
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetailNeg(4L))));

        BizException ex = assertThrows(BizException.class, () -> eventService.getPublishedDetail(4L));
        assertEquals(ErrorCode.EVENT_NOT_AVAILABLE, ex.getErrorCode());
    }

    @Test
    void sessionAndTicketTypeChanges_evictEventDetailCache() {
        eventService.getPublishedDetail(1L);
        assertTrue(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(1L))));

        LocalDateTime start = LocalDateTime.of(2027, 6, 1, 10, 0);
        SessionView session = scheduleService.createSession(2L, 1L,
                new SessionSaveRequest(2L, start, start.plusHours(2), start.minusHours(1)));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(1L))), "新增场次后详情缓存应删除");
        assertEquals(3, eventService.getPublishedDetail(1L).sessions().size());

        LocalDateTime newStart = LocalDateTime.of(2027, 6, 2, 14, 0);
        scheduleService.updateSession(2L, session.id(),
                new SessionSaveRequest(2L, newStart, newStart.plusHours(2), newStart.minusHours(1)));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(1L))));
        assertEquals(newStart, findSession(eventService.getPublishedDetail(1L), session.id()).startTime());

        TicketTypeView ticket = scheduleService.createTicketType(2L, session.id(),
                new TicketTypeSaveRequest("缓存测试票", "FREE", BigDecimal.ZERO, 10, 1));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(1L))));
        assertTrue(findSession(eventService.getPublishedDetail(1L), session.id()).ticketTypes().stream()
                .anyMatch(t -> t.id().equals(ticket.id())));

        scheduleService.updateTicketType(2L, ticket.id(), new TicketTypeUpdateRequest("缓存测试票改名", null, 20, 1));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(1L))));
        TicketTypeView updatedInDetail = findSession(eventService.getPublishedDetail(1L), session.id()).ticketTypes().stream()
                .filter(t -> t.id().equals(ticket.id())).findFirst().orElseThrow();
        assertEquals("缓存测试票改名", updatedInDetail.name());
        assertEquals(20, updatedInDetail.totalQuota());
        assertEquals(20, updatedInDetail.remainingQuota());

        scheduleService.deleteTicketType(2L, ticket.id());
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(1L))));
        assertTrue(findSession(eventService.getPublishedDetail(1L), session.id()).ticketTypes().isEmpty());

        scheduleService.deleteSession(2L, session.id());
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(1L))));
        assertEquals(2, eventService.getPublishedDetail(1L).sessions().size());
    }

    // ------------------------------------------------------------------ 字典缓存

    @Test
    void venueDictionary_cacheHitAndEvictsOnCreateAndUpdate() {
        List<VenueView> active = scheduleService.listVenues(true);
        assertTrue(active.stream().anyMatch(v -> v.name().equals("大学生活动中心主礼堂")));
        assertTrue(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_VENUES_ACTIVE)));
        List<VenueView> all = scheduleService.listVenues(false);
        assertEquals(4, all.size());
        assertTrue(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_VENUES_ALL)));
        long dictTtl = redis.getExpire(CacheKeys.DICT_VENUES_ACTIVE);
        assertTrue(dictTtl >= 240 && dictTtl <= 360, "字典 TTL 应在 5min ±20% 区间: " + dictTtl);

        jdbc.update("UPDATE venues SET name = ? WHERE id = 1", "直接改库的场地名");
        assertTrue(scheduleService.listVenues(true).stream()
                .anyMatch(v -> v.name().equals("大学生活动中心主礼堂")), "未失效前应命中缓存");

        VenueView created = scheduleService.createVenue(new VenueSaveRequest("新体育馆", "新校区", 500, "ACTIVE"));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_VENUES_ACTIVE)));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_VENUES_ALL)));
        List<VenueView> afterCreateActive = scheduleService.listVenues(true);
        assertTrue(afterCreateActive.stream().anyMatch(v -> v.id().equals(created.id())));
        assertTrue(afterCreateActive.stream().anyMatch(v -> v.name().equals("直接改库的场地名")));

        scheduleService.updateVenue(created.id(), new VenueSaveRequest("新体育馆(停用)", "新校区", 500, "DISABLED"));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_VENUES_ACTIVE)));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(CacheKeys.DICT_VENUES_ALL)));
        assertFalse(scheduleService.listVenues(true).stream().anyMatch(v -> v.id().equals(created.id())));
        assertTrue(scheduleService.listVenues(false).stream()
                .anyMatch(v -> v.id().equals(created.id()) && "DISABLED".equals(v.status())));
    }

    // ------------------------------------------------------------------ 击穿 / 并发 / 过期重建

    @Test
    void logicalExpiry_returnsStaleThenRebuildsAsynchronously() throws Exception {
        assertEquals("校园歌手大赛决赛", eventService.getPublishedDetail(1L).title());
        String key = CacheKeys.eventDetail(1L);
        jdbc.update("UPDATE events SET title = ? WHERE id = 1", "异步重建后的标题");

        String raw = redis.opsForValue().get(key);
        assertNotNull(raw);
        int separator = raw.indexOf('\n');
        assertTrue(separator > 0);
        redis.opsForValue().set(key, "1" + raw.substring(separator), Duration.ofMinutes(5));

        EventDetailView stale = eventService.getPublishedDetail(1L);
        assertEquals("校园歌手大赛决赛", stale.title(), "逻辑过期应立即可用旧值返回");

        long deadline = System.currentTimeMillis() + 5000;
        String title = null;
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
            title = eventService.getPublishedDetail(1L).title();
            if ("异步重建后的标题".equals(title)) {
                break;
            }
        }
        assertEquals("异步重建后的标题", title, "异步重建完成后应返回数据库新值");
        assertTrue(Boolean.TRUE.equals(redis.hasKey(key)));
        assertTrue(redis.opsForValue().get(key).contains("异步重建后的标题"));
    }

    @Test
    void logicalExpiry_whenEventOffline_rebuildEvictsStaleAndWritesNegative() throws Exception {
        eventService.getPublishedDetail(1L);
        String key = CacheKeys.eventDetail(1L);
        String negKey = CacheKeys.eventDetailNeg(1L);
        jdbc.update("UPDATE events SET status = 'OFFLINE' WHERE id = 1");

        String raw = redis.opsForValue().get(key);
        assertNotNull(raw);
        redis.opsForValue().set(key, "1" + raw.substring(raw.indexOf('\n')), Duration.ofMinutes(5));

        assertEquals("校园歌手大赛决赛", eventService.getPublishedDetail(1L).title());

        long deadline = System.currentTimeMillis() + 5000;
        BizException ex = null;
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
            try {
                eventService.getPublishedDetail(1L);
            } catch (BizException e) {
                ex = e;
                break;
            }
        }
        assertNotNull(ex, "异步重建发现活动已下架后，后续读取应返回 1013");
        assertEquals(ErrorCode.EVENT_NOT_AVAILABLE, ex.getErrorCode());
        assertTrue(Boolean.TRUE.equals(redis.hasKey(negKey)));
        assertFalse(Boolean.TRUE.equals(redis.hasKey(key)));
    }

    @Test
    void concurrentMisses_allSucceedAndBackfillCache() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<EventDetailView>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return eventService.getPublishedDetail(1L);
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            go.countDown();
            for (Future<EventDetailView> future : futures) {
                EventDetailView view = future.get(10, TimeUnit.SECONDS);
                assertEquals("校园歌手大赛决赛", view.title());
            }
        } finally {
            pool.shutdownNow();
        }
        assertTrue(Boolean.TRUE.equals(redis.hasKey(CacheKeys.eventDetail(1L))));
    }

    // ------------------------------------------------------------------ 名额路径不触碰详情缓存

    @Test
    void registration_doesNotEvictDetailCache_quotaRemainsDatabaseTruth() {
        assertEquals(99, ticketQuotaInDetail(eventService.getPublishedDetail(1L), 1L, 1L));
        String key = CacheKeys.eventDetail(1L);
        assertTrue(Boolean.TRUE.equals(redis.hasKey(key)));

        registrationService.register(8L, new RegisterRequest(1L, 1L, "cache-reg-1"));
        assertEquals(98, jdbc.queryForObject("SELECT remaining_quota FROM ticket_types WHERE id = 1", Integer.class));
        assertTrue(Boolean.TRUE.equals(redis.hasKey(key)), "报名改变余量不应主动失效详情缓存");
        assertEquals(99, ticketQuotaInDetail(eventService.getPublishedDetail(1L), 1L, 1L),
                "逻辑过期前详情缓存仍展示旧余量");

        redis.delete(key);
        assertEquals(98, ticketQuotaInDetail(eventService.getPublishedDetail(1L), 1L, 1L),
                "缓存失效后从数据库读取到真实余量");
    }

    // ------------------------------------------------------------------ 工具

    private static SessionView findSession(EventDetailView detail, Long sessionId) {
        return detail.sessions().stream().filter(s -> s.id().equals(sessionId)).findFirst().orElseThrow();
    }

    private static int ticketQuotaInDetail(EventDetailView detail, Long sessionId, Long ticketTypeId) {
        return findSession(detail, sessionId).ticketTypes().stream()
                .filter(t -> t.id().equals(ticketTypeId)).findFirst().orElseThrow().remainingQuota();
    }
}
