package org.yeyushengfaning.campuseventandeticketingplatform.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.CacheFacade;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.CacheRule;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.CacheRules;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.InventoryAuditView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.SessionSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.SessionView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeUpdateRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.VenueSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.VenueView;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Event;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.EventSession;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Registration;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.TicketInventoryAudit;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.TicketType;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.User;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Venue;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.WaitlistEntry;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventSessionMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.RegistrationMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.TicketInventoryAuditMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.TicketTypeMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.UserMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.VenueMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.WaitlistEntryMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.util.NoGenerator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 场地、活动场次、票种与名额管理（组织者端）以及名额变更审计、运营端审计查询。
 */
@Service
@RequiredArgsConstructor
public class ScheduleService {

    private final VenueMapper venueMapper;
    private final EventMapper eventMapper;
    private final EventSessionMapper sessionMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final TicketInventoryAuditMapper auditMapper;
    private final RegistrationMapper registrationMapper;
    private final WaitlistEntryMapper waitlistEntryMapper;
    private final UserMapper userMapper;
    private final EventService eventService;
    private final WaitlistService waitlistService;
    private final RedisQuotaSupport redisQuota;
    private final CacheFacade cacheFacade;
    private final CacheRules cacheRules;

    // ------------------------------------------------------------------ 场地

    public List<VenueView> listVenues(boolean activeOnly) {
        CacheRule<List<VenueView>> rule = activeOnly ? cacheRules.venuesActive : cacheRules.venuesAll;
        return cacheFacade.getOrLoad(rule, activeOnly, () -> loadVenuesFromDb(activeOnly));
    }

    private List<VenueView> loadVenuesFromDb(boolean activeOnly) {
        LambdaQueryWrapper<Venue> qw = new LambdaQueryWrapper<Venue>()
                .eq(activeOnly, Venue::getStatus, "ACTIVE")
                .orderByAsc(Venue::getId);
        return venueMapper.selectList(qw).stream()
                .map(v -> new VenueView(v.getId(), v.getName(), v.getLocation(), v.getCapacity(), v.getStatus()))
                .toList();
    }

    private void evictVenueCachesAfterCommit() {
        cacheFacade.evictAfterCommit(cacheRules.venuesActive, Boolean.TRUE);
        cacheFacade.evictAfterCommit(cacheRules.venuesAll, Boolean.FALSE);
    }

    @Transactional
    public VenueView createVenue(VenueSaveRequest req) {
        String name = req.name().strip();
        if (venueMapper.selectCount(new LambdaQueryWrapper<Venue>().eq(Venue::getName, name)) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "场地名称已存在");
        }
        Venue v = new Venue();
        v.setName(name);
        v.setLocation(blankToNull(req.location()));
        v.setCapacity(req.capacity());
        v.setStatus(req.status() == null || req.status().isBlank() ? "ACTIVE" : req.status().strip());
        LocalDateTime now = LocalDateTime.now();
        v.setCreatedAt(now);
        v.setUpdatedAt(now);
        try {
            venueMapper.insert(v);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.CONFLICT, "场地名称已存在");
        }
        evictVenueCachesAfterCommit();
        return new VenueView(v.getId(), v.getName(), v.getLocation(), v.getCapacity(), v.getStatus());
    }

    @Transactional
    public VenueView updateVenue(Long venueId, VenueSaveRequest req) {
        Venue v = venueMapper.selectById(venueId);
        if (v == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "场地不存在");
        }
        String name = req.name().strip();
        if (!name.equals(v.getName()) && venueMapper.selectCount(new LambdaQueryWrapper<Venue>()
                .eq(Venue::getName, name).ne(Venue::getId, venueId)) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "场地名称已存在");
        }
        v.setName(name);
        v.setLocation(blankToNull(req.location()));
        v.setCapacity(req.capacity());
        if (req.status() != null && !req.status().isBlank()) {
            v.setStatus(req.status().strip());
        }
        v.setUpdatedAt(LocalDateTime.now());
        venueMapper.updateById(v);
        evictVenueCachesAfterCommit();
        return new VenueView(v.getId(), v.getName(), v.getLocation(), v.getCapacity(), v.getStatus());
    }

    // ------------------------------------------------------------------ 场次

    @Transactional
    public SessionView createSession(Long organizerId, Long eventId, SessionSaveRequest req) {
        Event event = eventService.getOwnedEvent(organizerId, eventId);
        if (Enums.EventStatus.FINISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "活动已结束，不能新增场次");
        }
        validateSessionTimes(req);
        validateVenue(req.venueId());
        long conflicts = sessionMapper.countVenueConflict(req.venueId(), req.startTime(), req.endTime(), -1L);
        if (conflicts > 0) {
            throw new BizException(ErrorCode.VENUE_CONFLICT);
        }
        EventSession s = new EventSession();
        s.setEventId(eventId);
        s.setVenueId(req.venueId());
        s.setStartTime(req.startTime());
        s.setEndTime(req.endTime());
        s.setRegistrationDeadline(req.registrationDeadline());
        s.setStatus("ACTIVE");
        LocalDateTime now = LocalDateTime.now();
        s.setCreatedAt(now);
        s.setUpdatedAt(now);
        sessionMapper.insert(s);
        if (Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())) {
            eventService.notifyConfirmedUsers(eventId, "活动场次更新",
                    "活动「" + event.getTitle() + "」新增了场次，请前往活动详情页查看。");
        }
        cacheFacade.evictAfterCommit(cacheRules.eventDetail, eventId);
        return eventService.buildSessionView(s);
    }

    @Transactional
    public SessionView updateSession(Long organizerId, Long sessionId, SessionSaveRequest req) {
        EventSession s = loadOwnedSession(organizerId, sessionId);
        Event event = eventMapper.selectById(s.getEventId());
        if (event != null && Enums.EventStatus.FINISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "活动已结束，不能修改场次");
        }
        validateSessionTimes(req);
        validateVenue(req.venueId());
        long conflicts = sessionMapper.countVenueConflict(req.venueId(), req.startTime(), req.endTime(), sessionId);
        if (conflicts > 0) {
            throw new BizException(ErrorCode.VENUE_CONFLICT);
        }
        s.setVenueId(req.venueId());
        s.setStartTime(req.startTime());
        s.setEndTime(req.endTime());
        s.setRegistrationDeadline(req.registrationDeadline());
        s.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(s);
        if (event != null && Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())) {
            eventService.notifyConfirmedUsers(event.getId(), "活动场次变更",
                    "活动「" + event.getTitle() + "」的场次时间或场地有调整，请前往活动详情页确认最新安排。");
        }
        cacheFacade.evictAfterCommit(cacheRules.eventDetail, s.getEventId());
        return eventService.buildSessionView(s);
    }

    @Transactional
    public void deleteSession(Long organizerId, Long sessionId) {
        EventSession s = loadOwnedSession(organizerId, sessionId);
        Event event = eventMapper.selectById(s.getEventId());
        if (event != null && Enums.EventStatus.FINISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "活动已结束，不能删除场次");
        }
        long regs = registrationMapper.selectCount(new LambdaQueryWrapper<Registration>()
                .eq(Registration::getSessionId, sessionId));
        if (regs > 0) {
            throw new BizException(ErrorCode.CONFLICT, "该场次已有报名记录，无法删除");
        }
        List<TicketType> types = ticketTypeMapper.selectList(new LambdaQueryWrapper<TicketType>()
                .eq(TicketType::getSessionId, sessionId));
        for (TicketType t : types) {
            auditMapper.deleteByTicketTypeId(t.getId());
            ticketTypeMapper.deleteById(t.getId());
            evictQuotaAfterCommit(t.getId());
        }
        sessionMapper.deleteById(sessionId);
        cacheFacade.evictAfterCommit(cacheRules.eventDetail, s.getEventId());
    }

    private void validateSessionTimes(SessionSaveRequest req) {
        if (!req.startTime().isBefore(req.endTime())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "场次结束时间必须晚于开始时间");
        }
        if (req.registrationDeadline().isAfter(req.startTime())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "报名截止时间不能晚于场次开始时间");
        }
    }

    private void validateVenue(Long venueId) {
        Venue v = venueMapper.selectById(venueId);
        if (v == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "场地不存在");
        }
        if (!"ACTIVE".equals(v.getStatus())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "场地已停用，不能排期");
        }
    }

    private EventSession loadOwnedSession(Long organizerId, Long sessionId) {
        EventSession s = sessionMapper.selectById(sessionId);
        if (s == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        eventService.getOwnedEvent(organizerId, s.getEventId());
        return s;
    }

    // ------------------------------------------------------------------ 票种与名额

    @Transactional
    public TicketTypeView createTicketType(Long organizerId, Long sessionId, TicketTypeSaveRequest req) {
        EventSession session = loadOwnedSession(organizerId, sessionId);
        Event event = eventMapper.selectById(session.getEventId());
        if (event != null && Enums.EventStatus.FINISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "活动已结束，不能新增票种");
        }
        String kind = req.kind().strip().toUpperCase();
        if (!Enums.TicketKind.FREE.name().equals(kind) && !Enums.TicketKind.PAID.name().equals(kind)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "票种类型只能为 FREE 或 PAID");
        }
        BigDecimal price = req.price().setScale(2, RoundingMode.HALF_UP);
        if (Enums.TicketKind.FREE.name().equals(kind) && price.compareTo(BigDecimal.ZERO) != 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "免费票票价必须为 0");
        }
        if (Enums.TicketKind.PAID.name().equals(kind) && price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "付费票票价必须大于 0");
        }
        if (req.maxPerUser() > req.totalQuota()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "每人限购数不能大于总名额");
        }
        TicketType t = new TicketType();
        t.setSessionId(sessionId);
        t.setName(req.name().strip());
        t.setKind(kind);
        t.setPrice(price);
        t.setTotalQuota(req.totalQuota());
        t.setRemainingQuota(req.totalQuota());
        t.setMaxPerUser(req.maxPerUser());
        t.setStatus("ACTIVE");
        t.setVersion(0);
        LocalDateTime now = LocalDateTime.now();
        t.setCreatedAt(now);
        t.setUpdatedAt(now);
        ticketTypeMapper.insert(t);
        syncQuotaAfterCommit(t.getId());
        cacheFacade.evictAfterCommit(cacheRules.eventDetail, session.getEventId());
        return toView(t);
    }

    @Transactional
    public TicketTypeView updateTicketType(Long organizerId, Long ticketTypeId, TicketTypeUpdateRequest req) {
        TicketType t = ticketTypeMapper.selectById(ticketTypeId);
        if (t == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "票种不存在");
        }
        EventSession session = sessionMapper.selectById(t.getSessionId());
        if (session == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        Event event = eventService.getOwnedEvent(organizerId, session.getEventId());
        if (Enums.EventStatus.FINISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "活动已结束，不能修改票种");
        }
        String newName = req.name() != null && !req.name().isBlank() ? req.name().strip() : t.getName();
        BigDecimal newPrice = t.getPrice();
        if (req.price() != null) {
            BigDecimal p = req.price().setScale(2, RoundingMode.HALF_UP);
            if (Enums.TicketKind.FREE.name().equals(t.getKind())) {
                if (p.compareTo(BigDecimal.ZERO) != 0) {
                    throw new BizException(ErrorCode.BAD_REQUEST, "免费票票价必须为 0");
                }
            } else if (p.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BizException(ErrorCode.BAD_REQUEST, "付费票票价必须大于 0");
            }
            newPrice = p;
        }
        int effectiveTotal = req.totalQuota() != null ? req.totalQuota() : t.getTotalQuota();
        int newMaxPerUser = req.maxPerUser() != null ? req.maxPerUser() : t.getMaxPerUser();
        if (newMaxPerUser > effectiveTotal) {
            throw new BizException(ErrorCode.BAD_REQUEST, "每人限购数不能大于总名额");
        }
        if (req.totalQuota() != null) {
            int occupied = t.getTotalQuota() - t.getRemainingQuota();
            if (req.totalQuota() < occupied) {
                throw new BizException(ErrorCode.QUOTA_INVALID,
                        "总名额不能小于已占用名额（已报名或待支付 " + occupied + " 个）");
            }
        }
        ticketTypeMapper.update(null, new LambdaUpdateWrapper<TicketType>()
                .eq(TicketType::getId, ticketTypeId)
                .set(TicketType::getName, newName)
                .set(TicketType::getPrice, newPrice)
                .set(TicketType::getMaxPerUser, newMaxPerUser)
                .set(TicketType::getUpdatedAt, LocalDateTime.now()));

        if (req.totalQuota() != null && !req.totalQuota().equals(t.getTotalQuota())) {
            int newTotal = req.totalQuota();
            int oldTotal = t.getTotalQuota();
            boolean updated = false;
            for (int attempt = 0; attempt < 3 && !updated; attempt++) {
                TicketType cur = ticketTypeMapper.selectById(ticketTypeId);
                int occupied = cur.getTotalQuota() - cur.getRemainingQuota();
                if (newTotal < occupied) {
                    throw new BizException(ErrorCode.QUOTA_INVALID,
                            "总名额不能小于已占用名额（已报名或待支付 " + occupied + " 个）");
                }
                if (ticketTypeMapper.updateTotalQuota(ticketTypeId, newTotal, cur.getVersion()) == 1) {
                    oldTotal = cur.getTotalQuota();
                    updated = true;
                }
            }
            if (!updated) {
                throw new BizException(ErrorCode.CONFLICT, "名额正被并发修改，请稍后重试");
            }
            TicketInventoryAudit audit = new TicketInventoryAudit();
            audit.setTicketTypeId(ticketTypeId);
            audit.setOldTotalQuota(oldTotal);
            audit.setNewTotalQuota(newTotal);
            audit.setReason("组织者调整名额");
            audit.setOperatorId(organizerId);
            audit.setCreatedAt(LocalDateTime.now());
            auditMapper.insert(audit);
            if (newTotal > oldTotal) {
                waitlistService.notifyUpTo(ticketTypeId, newTotal - oldTotal);
            }
        }
        syncQuotaAfterCommit(ticketTypeId);
        cacheFacade.evictAfterCommit(cacheRules.eventDetail, session.getEventId());
        return toView(ticketTypeMapper.selectById(ticketTypeId));
    }

    @Transactional
    public void deleteTicketType(Long organizerId, Long ticketTypeId) {
        TicketType t = ticketTypeMapper.selectById(ticketTypeId);
        if (t == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "票种不存在");
        }
        EventSession session = sessionMapper.selectById(t.getSessionId());
        if (session == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        Event event = eventService.getOwnedEvent(organizerId, session.getEventId());
        if (Enums.EventStatus.FINISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "活动已结束，不能删除票种");
        }
        long regs = registrationMapper.selectCount(new LambdaQueryWrapper<Registration>()
                .eq(Registration::getTicketTypeId, ticketTypeId));
        long waits = waitlistEntryMapper.selectCount(new LambdaQueryWrapper<WaitlistEntry>()
                .eq(WaitlistEntry::getTicketTypeId, ticketTypeId));
        if (regs > 0 || waits > 0) {
            throw new BizException(ErrorCode.CONFLICT, "该票种已有报名或候补记录，无法删除");
        }
        auditMapper.deleteByTicketTypeId(ticketTypeId);
        ticketTypeMapper.deleteById(ticketTypeId);
        evictQuotaAfterCommit(ticketTypeId);
        cacheFacade.evictAfterCommit(cacheRules.eventDetail, session.getEventId());
    }

    // ------------------------------------------------------------------ 名额审计

    public PageResult<InventoryAuditView> listAudits(Long ticketTypeId, int page, int size) {
        LambdaQueryWrapper<TicketInventoryAudit> qw = new LambdaQueryWrapper<TicketInventoryAudit>()
                .eq(ticketTypeId != null, TicketInventoryAudit::getTicketTypeId, ticketTypeId)
                .orderByDesc(TicketInventoryAudit::getId);
        Page<TicketInventoryAudit> p = auditMapper.selectPage(new Page<>(page, size), qw);
        List<InventoryAuditView> views = p.getRecords().stream().map(a -> {
            TicketType tt = ticketTypeMapper.selectById(a.getTicketTypeId());
            EventSession session = tt != null ? sessionMapper.selectById(tt.getSessionId()) : null;
            Event event = session != null ? eventMapper.selectById(session.getEventId()) : null;
            User operator = userMapper.selectById(a.getOperatorId());
            return new InventoryAuditView(a.getId(), a.getTicketTypeId(), tt != null ? tt.getName() : null,
                    tt != null ? tt.getSessionId() : null, event != null ? event.getTitle() : null,
                    a.getOldTotalQuota(), a.getNewTotalQuota(), a.getReason(), a.getOperatorId(),
                    operator != null ? operator.getNickname() : null, a.getCreatedAt());
        }).toList();
        return new PageResult<>(views, p.getTotal(), p.getCurrent(), p.getSize());
    }

    // ------------------------------------------------------------------ 工具

    private TicketTypeView toView(TicketType t) {
        return new TicketTypeView(t.getId(), t.getSessionId(), t.getName(), t.getKind(), t.getPrice(),
                t.getTotalQuota(), t.getRemainingQuota(), t.getMaxPerUser(), t.getStatus());
    }

    private void syncQuotaAfterCommit(Long ticketTypeId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    TicketType fresh = ticketTypeMapper.selectById(ticketTypeId);
                    if (fresh != null) {
                        redisQuota.syncQuota(ticketTypeId, fresh.getRemainingQuota());
                    }
                }
            });
        } else {
            TicketType fresh = ticketTypeMapper.selectById(ticketTypeId);
            if (fresh != null) {
                redisQuota.syncQuota(ticketTypeId, fresh.getRemainingQuota());
            }
        }
    }

    private void evictQuotaAfterCommit(Long ticketTypeId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    redisQuota.evictQuota(ticketTypeId);
                }
            });
        } else {
            redisQuota.evictQuota(ticketTypeId);
        }
    }

    private static String blankToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip();
        return t.isEmpty() ? null : t;
    }
}
