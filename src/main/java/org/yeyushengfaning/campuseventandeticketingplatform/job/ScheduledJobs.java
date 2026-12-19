package org.yeyushengfaning.campuseventandeticketingplatform.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.yeyushengfaning.campuseventandeticketingplatform.agent.AgentPendingService;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.CacheFacade;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.CacheRules;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.EventBloomFilter;
import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.config.AppProperties;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Event;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.EventSession;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.OrderEntity;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Registration;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.TicketType;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Venue;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventSessionMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.OrderMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.RegistrationMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.TicketTypeMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.VenueMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.service.NotificationService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.RedisQuotaSupport;
import org.yeyushengfaning.campuseventandeticketingplatform.service.RegistrationService;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 定时任务：未支付订单超时取消、开场提醒、活动结束标记、过期待确认操作清理、Redis 余票缓存对账。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class ScheduledJobs {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final OrderMapper orderMapper;
    private final EventMapper eventMapper;
    private final EventSessionMapper sessionMapper;
    private final RegistrationMapper registrationMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final VenueMapper venueMapper;
    private final RegistrationService registrationService;
    private final NotificationService notificationService;
    private final AgentPendingService agentPendingService;
    private final RedisQuotaSupport redisQuota;
    private final AppProperties appProperties;
    private final EventBloomFilter eventBloomFilter;
    private final CacheFacade cacheFacade;
    private final CacheRules cacheRules;

    /**
     * 每 30 秒扫描超时未支付订单：取消订单、失效报名、回补名额并通知候补者。
     */
    @Scheduled(initialDelay = 20000, fixedDelay = 30000)
    public void expireUnpaidOrders() {
        try {
            List<OrderEntity> orders = orderMapper.selectList(new LambdaQueryWrapper<OrderEntity>()
                    .eq(OrderEntity::getStatus, Enums.OrderStatus.PENDING_PAYMENT.name())
                    .le(OrderEntity::getExpireAt, LocalDateTime.now())
                    .last("LIMIT 100"));
            for (OrderEntity order : orders) {
                try {
                    boolean done = registrationService.expireOrder(order.getId());
                    if (done) {
                        log.info("超时订单已取消并释放名额 orderNo={}", order.getOrderNo());
                    }
                } catch (Exception e) {
                    log.warn("处理超时订单失败 orderId={}: {}", order.getId(), e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("扫描超时订单失败: {}", e.getMessage());
        }
    }

    /**
     * 每分钟扫描即将开场的场次（默认开场前 120 分钟），给已确认报名用户发送一次站内提醒。
     */
    @Scheduled(initialDelay = 15000, fixedDelay = 60000)
    public void sendStartReminders() {
        try {
            LocalDateTime now = LocalDateTime.now();
            int advance = appProperties.getRegistration().getReminderAdvanceMinutes();
            List<EventSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<EventSession>()
                    .eq(EventSession::getStatus, "ACTIVE")
                    .gt(EventSession::getStartTime, now)
                    .le(EventSession::getStartTime, now.plusMinutes(advance)));
            for (EventSession session : sessions) {
                Event event = eventMapper.selectById(session.getEventId());
                if (event == null || !Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())) {
                    continue;
                }
                Venue venue = session.getVenueId() != null ? venueMapper.selectById(session.getVenueId()) : null;
                List<Registration> regs = registrationMapper.selectList(new LambdaQueryWrapper<Registration>()
                        .eq(Registration::getSessionId, session.getId())
                        .eq(Registration::getStatus, Enums.RegistrationStatus.CONFIRMED.name()));
                for (Registration reg : regs) {
                    if (notificationService.exists(reg.getUserId(), Enums.NotificationType.EVENT_REMINDER, session.getId())) {
                        continue;
                    }
                    notificationService.send(reg.getUserId(), Enums.NotificationType.EVENT_REMINDER, "活动开场提醒",
                            "你报名的「" + event.getTitle() + "」将于 " + session.getStartTime().format(TIME_FMT)
                                    + " 在 " + (venue != null ? venue.getName() : (event.getLocation() == null ? "活动地点" : event.getLocation()))
                                    + " 开场，请提前到场并凭电子票二维码入场。", session.getId());
                }
            }
        } catch (Exception e) {
            log.warn("发送开场提醒失败: {}", e.getMessage());
        }
    }

    /**
     * 每分钟把所有场次均已结束的已发布活动标记为 FINISHED。
     */
    @Scheduled(initialDelay = 25000, fixedDelay = 60000)
    public void finishEndedEvents() {
        try {
            List<Event> events = eventMapper.selectList(new LambdaQueryWrapper<Event>()
                    .eq(Event::getStatus, Enums.EventStatus.PUBLISHED.name()));
            LocalDateTime now = LocalDateTime.now();
            for (Event event : events) {
                List<EventSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<EventSession>()
                        .eq(EventSession::getEventId, event.getId()));
                boolean ended = sessions.isEmpty() || sessions.stream().allMatch(s -> s.getEndTime().isBefore(now));
                if (ended) {
                    event.setStatus(Enums.EventStatus.FINISHED.name());
                    event.setUpdatedAt(now);
                    eventMapper.updateById(event);
                    cacheFacade.evict(cacheRules.eventDetail, event.getId());
                    cacheFacade.evict(cacheRules.eventCategories, "all");
                }
            }
        } catch (Exception e) {
            log.warn("标记活动结束失败: {}", e.getMessage());
        }
    }

    /**
     * 每分钟清理过期的 AI 待确认报名操作。
     */
    @Scheduled(initialDelay = 30000, fixedDelay = 60000)
    public void expirePendingActions() {
        try {
            int count = agentPendingService.expireOverdue();
            if (count > 0) {
                log.info("已过期 AI 待确认操作 {} 条", count);
            }
        } catch (Exception e) {
            log.warn("清理过期待确认操作失败: {}", e.getMessage());
        }
    }

    /**
     * 每日全量重建已发布活动布隆过滤器，清理已下架 / 已结束活动的残留标记。
     */
    @Scheduled(cron = "${app.cache.bloom-rebuild-cron:0 0 3 * * ?}")
    public void rebuildEventBloom() {
        try {
            eventBloomFilter.rebuild();
        } catch (Exception e) {
            log.warn("重建活动布隆过滤器失败: {}", e.getMessage());
        }
    }

    /**
     * 每 2 分钟用数据库真实余票对账 Redis 余票缓存，修正缓存偏差。
     */
    @Scheduled(initialDelay = 45000, fixedDelay = 120000)
    public void reconcileQuotaCache() {
        try {
            List<TicketType> types = ticketTypeMapper.selectList(null);
            for (TicketType t : types) {
                Integer cached = redisQuota.cachedQuota(t.getId());
                if (cached != null) {
                    int dbRemaining = t.getRemainingQuota() == null ? 0 : Math.max(t.getRemainingQuota(), 0);
                    if (cached != dbRemaining) {
                        redisQuota.syncQuota(t.getId(), dbRemaining);
                        log.info("对账修正余票缓存 ticketTypeId={} cache={} db={}", t.getId(), cached, dbRemaining);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("对账余票缓存失败: {}", e.getMessage());
        }
    }
}
