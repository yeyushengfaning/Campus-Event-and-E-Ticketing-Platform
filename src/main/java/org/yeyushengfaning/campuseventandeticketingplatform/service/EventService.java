package org.yeyushengfaning.campuseventandeticketingplatform.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.CacheFacade;
import org.yeyushengfaning.campuseventandeticketingplatform.cache.CacheRules;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.ReviewRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventDetailView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventListItem;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventSaveRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.NotifyRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.SessionView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeView;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Event;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.EventSession;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.OrganizerProfile;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Registration;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.TicketType;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.User;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Venue;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventSessionMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.OrganizerProfileMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.RegistrationMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.TicketTypeMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.UserMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.VenueMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 活动查询、组织者活动管理、运营审核与下架、活动变更通知。
 */
@Service
@RequiredArgsConstructor
public class EventService {

    private final EventMapper eventMapper;
    private final EventSessionMapper sessionMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final VenueMapper venueMapper;
    private final UserMapper userMapper;
    private final OrganizerProfileMapper organizerProfileMapper;
    private final RegistrationMapper registrationMapper;
    private final NotificationService notificationService;
    private final CacheFacade cacheFacade;
    private final CacheRules cacheRules;

    // ------------------------------------------------------------------ 参与者查询

    public PageResult<EventListItem> listPublished(String keyword, String category, String tag,
                                                  LocalDate dateFrom, LocalDate dateTo, int page, int size) {
        LambdaQueryWrapper<Event> qw = new LambdaQueryWrapper<Event>()
                .eq(Event::getStatus, Enums.EventStatus.PUBLISHED.name());
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.strip();
            qw.and(w -> w.like(Event::getTitle, kw).or().like(Event::getDescription, kw)
                    .or().like(Event::getTags, kw).or().like(Event::getLocation, kw));
        }
        if (category != null && !category.isBlank()) {
            qw.eq(Event::getCategory, category.strip());
        }
        if (tag != null && !tag.isBlank()) {
            qw.like(Event::getTags, tag.strip());
        }
        if (dateFrom != null || dateTo != null) {
            LambdaQueryWrapper<EventSession> sq = new LambdaQueryWrapper<>();
            if (dateFrom != null) {
                sq.ge(EventSession::getStartTime, dateFrom.atStartOfDay());
            }
            if (dateTo != null) {
                sq.lt(EventSession::getStartTime, dateTo.plusDays(1).atStartOfDay());
            }
            List<Long> eventIds = sessionMapper.selectList(sq).stream()
                    .map(EventSession::getEventId).filter(Objects::nonNull).distinct().toList();
            if (eventIds.isEmpty()) {
                return new PageResult<>(List.of(), 0, page, size);
            }
            qw.in(Event::getId, eventIds);
        }
        qw.orderByDesc(Event::getPublishedAt).orderByDesc(Event::getId);
        Page<Event> p = eventMapper.selectPage(new Page<>(page, size), qw);
        List<EventListItem> items = p.getRecords().stream().map(this::buildListItem).toList();
        return new PageResult<>(items, p.getTotal(), p.getCurrent(), p.getSize());
    }

    public List<String> listPublishedCategories() {
        return cacheFacade.getOrLoad(cacheRules.eventCategories, "all", eventMapper::selectPublishedCategories);
    }

    public EventDetailView getPublishedDetail(Long eventId) {
        return cacheFacade.getOrLoad(cacheRules.eventDetail, eventId, () -> loadPublishedDetailFromDb(eventId));
    }

    private EventDetailView loadPublishedDetailFromDb(Long eventId) {
        Event event = eventMapper.selectById(eventId);
        if (event == null || !Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.EVENT_NOT_AVAILABLE);
        }
        return buildDetail(event);
    }

    private void evictPublicEventCaches(Long eventId) {
        cacheFacade.evictAfterCommit(cacheRules.eventDetail, eventId);
        cacheFacade.evictAfterCommit(cacheRules.eventCategories, "all");
    }

    public EventDetailView getDetailForOrganizer(Long organizerId, Long eventId) {
        return buildDetail(getOwnedEvent(organizerId, eventId));
    }

    public EventDetailView getDetailForAdmin(Long eventId) {
        Event event = eventMapper.selectById(eventId);
        if (event == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "活动不存在");
        }
        return buildDetail(event);
    }

    // ------------------------------------------------------------------ 组织者管理

    public PageResult<EventListItem> listOrganizerEvents(Long organizerId, String status, String keyword, int page, int size) {
        LambdaQueryWrapper<Event> qw = new LambdaQueryWrapper<Event>()
                .eq(Event::getOrganizerId, organizerId)
                .eq(status != null && !status.isBlank(), Event::getStatus, status)
                .like(keyword != null && !keyword.isBlank(), Event::getTitle, keyword == null ? "" : keyword.strip())
                .orderByDesc(Event::getCreatedAt).orderByDesc(Event::getId);
        Page<Event> p = eventMapper.selectPage(new Page<>(page, size), qw);
        List<EventListItem> items = p.getRecords().stream().map(this::buildListItem).toList();
        return new PageResult<>(items, p.getTotal(), p.getCurrent(), p.getSize());
    }

    @Transactional
    public EventDetailView createEvent(Long organizerId, EventSaveRequest req) {
        Event event = new Event();
        event.setTitle(req.title().strip());
        event.setCategory(req.category().strip());
        event.setTags(blankToNull(req.tags()));
        event.setLocation(blankToNull(req.location()));
        event.setCoverUrl(blankToNull(req.coverUrl()));
        event.setDescription(blankToNull(req.description()));
        event.setNotice(blankToNull(req.notice()));
        event.setOrganizerId(organizerId);
        event.setStatus(Enums.EventStatus.PENDING_REVIEW.name());
        LocalDateTime now = LocalDateTime.now();
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        eventMapper.insert(event);
        return buildDetail(event);
    }

    @Transactional
    public EventDetailView updateEvent(Long organizerId, Long eventId, EventSaveRequest req) {
        Event event = getOwnedEvent(organizerId, eventId);
        if (Enums.EventStatus.FINISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "活动已结束，不能修改");
        }
        boolean wasPublishedOrOffline = Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())
                || Enums.EventStatus.OFFLINE.name().equals(event.getStatus());
        boolean wasRejected = Enums.EventStatus.REJECTED.name().equals(event.getStatus());
        event.setTitle(req.title().strip());
        event.setCategory(req.category().strip());
        event.setTags(blankToNull(req.tags()));
        event.setLocation(blankToNull(req.location()));
        event.setCoverUrl(blankToNull(req.coverUrl()));
        event.setDescription(blankToNull(req.description()));
        event.setNotice(blankToNull(req.notice()));
        if (wasRejected) {
            event.setStatus(Enums.EventStatus.PENDING_REVIEW.name());
            event.setRejectReason(null);
            event.setReviewedBy(null);
            event.setReviewedAt(null);
        }
        event.setUpdatedAt(LocalDateTime.now());
        eventMapper.updateById(event);
        if (wasPublishedOrOffline) {
            notifyConfirmedUsers(eventId, "活动信息变更",
                    "组织者更新了活动「" + event.getTitle() + "」的信息，请留意最新安排。");
        }
        evictPublicEventCaches(eventId);
        return buildDetail(eventMapper.selectById(eventId));
    }

    @Transactional
    public EventDetailView submitEvent(Long organizerId, Long eventId) {
        Event event = getOwnedEvent(organizerId, eventId);
        if (Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "活动已发布，无需重复提交审核");
        }
        if (Enums.EventStatus.FINISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "活动已结束，不能重新提交审核");
        }
        long sessionCount = sessionMapper.selectCount(new LambdaQueryWrapper<EventSession>().eq(EventSession::getEventId, eventId));
        if (sessionCount == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先为活动配置至少一个场次后再提交审核");
        }
        List<EventSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<EventSession>().eq(EventSession::getEventId, eventId));
        long ticketTypeCount = ticketTypeMapper.selectCount(new LambdaQueryWrapper<TicketType>()
                .in(TicketType::getSessionId, sessions.stream().map(EventSession::getId).toList()));
        if (ticketTypeCount == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先为场次配置至少一个票种后再提交审核");
        }
        event.setStatus(Enums.EventStatus.PENDING_REVIEW.name());
        event.setRejectReason(null);
        event.setReviewedBy(null);
        event.setReviewedAt(null);
        event.setUpdatedAt(LocalDateTime.now());
        eventMapper.updateById(event);
        evictPublicEventCaches(eventId);
        return buildDetail(event);
    }

    @Transactional
    public EventDetailView offlineByOrganizer(Long organizerId, Long eventId) {
        Event event = getOwnedEvent(organizerId, eventId);
        if (!Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "仅已发布的活动可以下架");
        }
        event.setStatus(Enums.EventStatus.OFFLINE.name());
        event.setUpdatedAt(LocalDateTime.now());
        eventMapper.updateById(event);
        notifyConfirmedUsers(eventId, "活动已下架",
                "活动「" + event.getTitle() + "」已被组织者下架，后续报名停止，请留意后续通知。");
        evictPublicEventCaches(eventId);
        return buildDetail(event);
    }

    @Transactional
    public int notifyParticipants(Long organizerId, Long eventId, NotifyRequest req) {
        Event event = getOwnedEvent(organizerId, eventId);
        List<Registration> regs = registrationMapper.selectList(new LambdaQueryWrapper<Registration>()
                .eq(Registration::getEventId, eventId)
                .eq(Registration::getStatus, Enums.RegistrationStatus.CONFIRMED.name()));
        for (Registration reg : regs) {
            notificationService.send(reg.getUserId(), Enums.NotificationType.EVENT_CHANGED, req.title().strip(),
                    req.content().strip(), eventId);
        }
        return regs.size();
    }

    public void notifyConfirmedUsers(Long eventId, String title, String content) {
        List<Registration> regs = registrationMapper.selectList(new LambdaQueryWrapper<Registration>()
                .eq(Registration::getEventId, eventId)
                .eq(Registration::getStatus, Enums.RegistrationStatus.CONFIRMED.name()));
        for (Registration reg : regs) {
            notificationService.send(reg.getUserId(), Enums.NotificationType.EVENT_CHANGED, title, content, eventId);
        }
    }

    // ------------------------------------------------------------------ 运营审核

    public PageResult<EventListItem> listAllForAdmin(String status, String keyword, int page, int size) {
        LambdaQueryWrapper<Event> qw = new LambdaQueryWrapper<Event>()
                .eq(status != null && !status.isBlank(), Event::getStatus, status)
                .like(keyword != null && !keyword.isBlank(), Event::getTitle, keyword == null ? "" : keyword.strip())
                .orderByDesc(Event::getCreatedAt).orderByDesc(Event::getId);
        Page<Event> p = eventMapper.selectPage(new Page<>(page, size), qw);
        List<EventListItem> items = p.getRecords().stream().map(this::buildListItem).toList();
        return new PageResult<>(items, p.getTotal(), p.getCurrent(), p.getSize());
    }

    @Transactional
    public EventDetailView review(Long adminId, Long eventId, ReviewRequest req) {
        Event event = eventMapper.selectById(eventId);
        if (event == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "活动不存在");
        }
        if (!Enums.EventStatus.PENDING_REVIEW.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "仅待审核状态的活动可以审核");
        }
        LocalDateTime now = LocalDateTime.now();
        event.setReviewedBy(adminId);
        event.setReviewedAt(now);
        event.setUpdatedAt(now);
        if (Boolean.TRUE.equals(req.approved())) {
            event.setStatus(Enums.EventStatus.PUBLISHED.name());
            event.setPublishedAt(now);
            event.setRejectReason(null);
            eventMapper.updateById(event);
            notificationService.send(event.getOrganizerId(), Enums.NotificationType.EVENT_CHANGED, "活动审核通过",
                    "你提交的活动「" + event.getTitle() + "」已通过审核并发布，学生现在可以查看并报名。", event.getId());
        } else {
            if (req.reason() == null || req.reason().isBlank()) {
                throw new BizException(ErrorCode.BAD_REQUEST, "驳回活动时必须填写驳回原因");
            }
            event.setStatus(Enums.EventStatus.REJECTED.name());
            event.setRejectReason(req.reason().strip());
            eventMapper.updateById(event);
            notificationService.send(event.getOrganizerId(), Enums.NotificationType.EVENT_CHANGED, "活动审核未通过",
                    "你提交的活动「" + event.getTitle() + "」未通过审核，原因：" + event.getRejectReason()
                            + "。请修改后重新提交审核。", event.getId());
        }
        evictPublicEventCaches(eventId);
        if (Boolean.TRUE.equals(req.approved())) {
            cacheFacade.addToBloom(cacheRules.eventDetail, eventId);
        }
        return buildDetail(event);
    }

    @Transactional
    public EventDetailView offlineByAdmin(Long eventId) {
        Event event = eventMapper.selectById(eventId);
        if (event == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "活动不存在");
        }
        if (!Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "仅已发布的活动可以下架");
        }
        event.setStatus(Enums.EventStatus.OFFLINE.name());
        event.setUpdatedAt(LocalDateTime.now());
        eventMapper.updateById(event);
        notifyConfirmedUsers(eventId, "活动已下架",
                "活动「" + event.getTitle() + "」已被平台运营下架，后续报名停止，请留意后续通知。");
        notificationService.send(event.getOrganizerId(), Enums.NotificationType.EVENT_CHANGED, "活动已被平台下架",
                "你的活动「" + event.getTitle() + "」已被平台运营下架，如有疑问请联系平台运营。", eventId);
        evictPublicEventCaches(eventId);
        return buildDetail(event);
    }

    /**
     * 实时检查某场次/票种的名额与可报名状态。
     */
    public org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketAvailability checkTicketAvailability(
            Long sessionId, Long ticketTypeId) {
        EventSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        TicketType tt = ticketTypeMapper.selectById(ticketTypeId);
        if (tt == null || !tt.getSessionId().equals(sessionId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "票种不存在或不属于该场次");
        }
        Event event = eventMapper.selectById(session.getEventId());
        Venue venue = session.getVenueId() != null ? venueMapper.selectById(session.getVenueId()) : null;
        LocalDateTime now = LocalDateTime.now();
        boolean open = event != null && Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())
                && "ACTIVE".equals(session.getStatus())
                && "ACTIVE".equals(tt.getStatus())
                && now.isBefore(session.getRegistrationDeadline())
                && now.isBefore(session.getStartTime());
        int remaining = tt.getRemainingQuota() == null ? 0 : tt.getRemainingQuota();
        boolean soldOut = remaining <= 0;
        return new org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketAvailability(
                event != null ? event.getId() : null, event != null ? event.getTitle() : null,
                sessionId, venue != null ? venue.getName() : null, session.getStartTime(), session.getEndTime(),
                session.getRegistrationDeadline(), ticketTypeId, tt.getName(), tt.getKind(), tt.getPrice(),
                tt.getTotalQuota(), tt.getRemainingQuota(), tt.getMaxPerUser(), open, soldOut, open && soldOut);
    }

    // ------------------------------------------------------------------ 通用

    public Event getOwnedEvent(Long organizerId, Long eventId) {
        Event event = eventMapper.selectById(eventId);
        if (event == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "活动不存在");
        }
        if (!event.getOrganizerId().equals(organizerId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能管理本人名下的活动");
        }
        return event;
    }

    public SessionView buildSessionView(EventSession session) {
        Venue venue = session.getVenueId() != null ? venueMapper.selectById(session.getVenueId()) : null;
        List<TicketType> ticketTypes = ticketTypeMapper.selectList(new LambdaQueryWrapper<TicketType>()
                .eq(TicketType::getSessionId, session.getId()).orderByAsc(TicketType::getId));
        List<TicketTypeView> typeViews = ticketTypes.stream()
                .map(t -> new TicketTypeView(t.getId(), t.getSessionId(), t.getName(), t.getKind(), t.getPrice(),
                        t.getTotalQuota(), t.getRemainingQuota(), t.getMaxPerUser(), t.getStatus()))
                .toList();
        return new SessionView(session.getId(), session.getEventId(), session.getVenueId(),
                venue != null ? venue.getName() : null, venue != null ? venue.getLocation() : null,
                venue != null ? venue.getCapacity() : null,
                session.getStartTime(), session.getEndTime(), session.getRegistrationDeadline(), session.getStatus(), typeViews);
    }

    private EventListItem buildListItem(Event e) {
        User organizer = userMapper.selectById(e.getOrganizerId());
        OrganizerProfile profile = organizerProfileMapper.selectOne(
                new LambdaQueryWrapper<OrganizerProfile>().eq(OrganizerProfile::getUserId, e.getOrganizerId()));
        List<EventSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<EventSession>()
                .eq(EventSession::getEventId, e.getId()).orderByAsc(EventSession::getStartTime));
        LocalDateTime earliest = null;
        LocalDateTime latest = null;
        List<Long> sessionIds = new ArrayList<>();
        for (EventSession s : sessions) {
            sessionIds.add(s.getId());
            if (earliest == null || s.getStartTime().isBefore(earliest)) {
                earliest = s.getStartTime();
            }
            if (latest == null || s.getEndTime().isAfter(latest)) {
                latest = s.getEndTime();
            }
        }
        BigDecimal minPrice = null;
        int totalQuota = 0;
        int remaining = 0;
        if (!sessionIds.isEmpty()) {
            List<TicketType> types = ticketTypeMapper.selectList(new LambdaQueryWrapper<TicketType>()
                    .in(TicketType::getSessionId, sessionIds));
            for (TicketType t : types) {
                if (minPrice == null || t.getPrice().compareTo(minPrice) < 0) {
                    minPrice = t.getPrice();
                }
                totalQuota += t.getTotalQuota() == null ? 0 : t.getTotalQuota();
                remaining += t.getRemainingQuota() == null ? 0 : Math.max(t.getRemainingQuota(), 0);
            }
        }
        return new EventListItem(e.getId(), e.getTitle(), e.getCategory(), e.getTags(), e.getLocation(),
                e.getOrganizerId(), organizer != null ? organizer.getNickname() : null,
                profile != null ? profile.getOrgName() : null, e.getCoverUrl(), e.getDescription(), e.getStatus(),
                e.getRejectReason(), earliest, latest, minPrice, totalQuota, remaining, sessions.size(), e.getCreatedAt());
    }

    private EventDetailView buildDetail(Event e) {
        User organizer = userMapper.selectById(e.getOrganizerId());
        OrganizerProfile profile = organizerProfileMapper.selectOne(
                new LambdaQueryWrapper<OrganizerProfile>().eq(OrganizerProfile::getUserId, e.getOrganizerId()));
        List<EventSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<EventSession>()
                .eq(EventSession::getEventId, e.getId()).orderByAsc(EventSession::getStartTime).orderByAsc(EventSession::getId));
        List<SessionView> sessionViews = sessions.stream().map(this::buildSessionView)
                .sorted(Comparator.comparing(SessionView::startTime)).toList();
        return new EventDetailView(e.getId(), e.getTitle(), e.getCategory(), e.getTags(), e.getLocation(),
                e.getOrganizerId(), organizer != null ? organizer.getNickname() : null,
                profile != null ? profile.getOrgName() : null, profile != null ? profile.getContact() : null,
                e.getCoverUrl(), e.getDescription(), e.getNotice(), e.getStatus(), e.getRejectReason(),
                e.getCreatedAt(), e.getUpdatedAt(), sessionViews);
    }

    private static String blankToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip();
        return t.isEmpty() ? null : t;
    }
}
