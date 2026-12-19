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

    /**
     * 公开活动分页检索：只返回 PUBLISHED 状态的活动，支持关键词（标题 / 介绍 / 标签 / 地点）、
     * 分类、标签与场次开始日期范围筛选，按发布时间与 ID 倒序。
     *
     * @param keyword  关键词，可为空
     * @param category 分类，可为空
     * @param tag      标签，可为空
     * @param dateFrom 场次开始日期下限（含当天），可为空
     * @param dateTo   场次开始日期上限（含当天），可为空
     * @param page     页码（从 1 开始）
     * @param size     每页条数
     * @return 活动列表分页结果
     */
    public PageResult<EventListItem> listPublished(String keyword, String category, String tag,
                                                  LocalDate dateFrom, LocalDate dateTo, int page, int size) {
        LambdaQueryWrapper<Event> qw = new LambdaQueryWrapper<Event>()
                .eq(Event::getStatus, Enums.EventStatus.PUBLISHED.name());
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.strip();
            // 关键词在标题、介绍、标签、地点中任意匹配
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
            // 先按日期筛出符合条件的场次所属活动，再限制活动 ID 范围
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

    /**
     * 查询「已发布活动分类」字典（带 Redis 读缓存，写操作事务提交后失效）。
     *
     * @return 去重后的已发布活动分类列表
     */
    public List<String> listPublishedCategories() {
        return cacheFacade.getOrLoad(cacheRules.eventCategories, "all", eventMapper::selectPublishedCategories);
    }

    /**
     * 查询公开活动详情（带 Redis 读缓存与防穿透 / 击穿 / 雪崩防护）。
     * 活动不存在或未发布时抛出 1013，并由缓存门面写入短期负缓存。
     *
     * @param eventId 活动 ID
     * @return 活动详情视图
     * @throws BizException 活动不存在或不是 PUBLISHED 状态时返回 EVENT_NOT_AVAILABLE
     */
    public EventDetailView getPublishedDetail(Long eventId) {
        return cacheFacade.getOrLoad(cacheRules.eventDetail, eventId, () -> loadPublishedDetailFromDb(eventId));
    }

    /**
     * 公开活动详情的数据库回源方法：校验活动存在且已发布，再组装完整详情。
     *
     * @param eventId 活动 ID
     * @return 活动详情视图
     * @throws BizException 活动不存在或未发布时返回 EVENT_NOT_AVAILABLE
     */
    private EventDetailView loadPublishedDetailFromDb(Long eventId) {
        Event event = eventMapper.selectById(eventId);
        if (event == null || !Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.EVENT_NOT_AVAILABLE);
        }
        return buildDetail(event);
    }

    /**
     * 活动公开信息发生变化时，在事务提交后失效「活动详情」正 / 负缓存与「已发布分类」字典缓存。
     *
     * @param eventId 发生变化的活动 ID
     */
    private void evictPublicEventCaches(Long eventId) {
        cacheFacade.evictAfterCommit(cacheRules.eventDetail, eventId);
        cacheFacade.evictAfterCommit(cacheRules.eventCategories, "all");
    }

    /**
     * 组织者查看本人活动详情（走归属校验，不读写缓存）。
     *
     * @param organizerId 当前组织者用户 ID
     * @param eventId     活动 ID
     * @return 活动详情视图
     * @throws BizException 活动不存在返回 NOT_FOUND；不属于当前组织者返回 FORBIDDEN
     */
    public EventDetailView getDetailForOrganizer(Long organizerId, Long eventId) {
        return buildDetail(getOwnedEvent(organizerId, eventId));
    }

    /**
     * 运营管理员查看任意活动详情（不校验归属，不读写缓存）。
     *
     * @param eventId 活动 ID
     * @return 活动详情视图
     * @throws BizException 活动不存在时返回 NOT_FOUND
     */
    public EventDetailView getDetailForAdmin(Long eventId) {
        Event event = eventMapper.selectById(eventId);
        if (event == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "活动不存在");
        }
        return buildDetail(event);
    }

    // ------------------------------------------------------------------ 组织者管理

    /**
     * 分页查询组织者本人名下的活动列表，可按状态筛选、按标题模糊搜索，按创建时间倒序。
     *
     * @param organizerId 当前组织者用户 ID
     * @param status      活动状态筛选，可为空
     * @param keyword     标题关键词，可为空
     * @param page        页码（从 1 开始）
     * @param size        每页条数
     * @return 活动列表分页结果
     */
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

    /**
     * 组织者新建活动，初始状态为 PENDING_REVIEW（待审核），不会立即公开。
     *
     * @param organizerId 当前组织者用户 ID
     * @param req         活动保存请求
     * @return 新建活动的详情视图
     */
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
        // 新建活动统一进入待审核，由运营审核通过后才变为 PUBLISHED
        event.setStatus(Enums.EventStatus.PENDING_REVIEW.name());
        LocalDateTime now = LocalDateTime.now();
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        eventMapper.insert(event);
        return buildDetail(event);
    }

    /**
     * 编辑本人活动信息：
     * <ul>
     *   <li>已结束活动不可修改；</li>
     *   <li>已驳回活动修改后自动重新进入待审核，并清空驳回原因与审核信息；</li>
     *   <li>已发布 / 已下架活动修改会通知已确认报名用户；</li>
     *   <li>事务提交后失效公开详情与分类字典缓存。</li>
     * </ul>
     *
     * @param organizerId 当前组织者用户 ID
     * @param eventId     活动 ID
     * @param req         活动保存请求
     * @return 更新后的活动详情视图
     * @throws BizException 活动不属于当前组织者、活动已结束等时抛出
     */
    @Transactional
    public EventDetailView updateEvent(Long organizerId, Long eventId, EventSaveRequest req) {
        Event event = getOwnedEvent(organizerId, eventId);
        if (Enums.EventStatus.FINISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "活动已结束，不能修改");
        }
        // 记录修改前状态，用于决定是否需要通知已确认用户、是否自动重新提交审核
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
            // 驳回后修改视为重新提交，回到待审核并清理上次审核痕迹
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

    /**
     * 组织者提交活动审核：校验活动未发布、未结束且已配置至少一个场次和一个票种，
     * 然后将状态置为 PENDING_REVIEW，清空历史驳回 / 审核信息，并失效公开缓存。
     *
     * @param organizerId 当前组织者用户 ID
     * @param eventId     活动 ID
     * @return 提交后的活动详情视图
     * @throws BizException 活动状态不允许提交或未配置场次 / 票种时抛出
     */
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

    /**
     * 组织者下架本人已发布的活动：状态置为 OFFLINE，通知已确认报名用户，并失效公开缓存。
     * 下架不自动退票与回补名额。
     *
     * @param organizerId 当前组织者用户 ID
     * @param eventId     活动 ID
     * @return 下架后的活动详情视图
     * @throws BizException 活动不属于当前组织者或不是已发布状态时抛出
     */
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

    /**
     * 组织者向本人活动中所有已确认报名用户发送自定义变更通知。
     *
     * @param organizerId 当前组织者用户 ID
     * @param eventId     活动 ID
     * @param req         通知请求（标题、内容）
     * @return 实际发送的通知条数
     */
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

    /**
     * 向活动的所有已确认报名用户发送活动变更类站内通知（供其他服务复用）。
     *
     * @param eventId 活动 ID
     * @param title   通知标题
     * @param content 通知正文
     */
    public void notifyConfirmedUsers(Long eventId, String title, String content) {
        List<Registration> regs = registrationMapper.selectList(new LambdaQueryWrapper<Registration>()
                .eq(Registration::getEventId, eventId)
                .eq(Registration::getStatus, Enums.RegistrationStatus.CONFIRMED.name()));
        for (Registration reg : regs) {
            notificationService.send(reg.getUserId(), Enums.NotificationType.EVENT_CHANGED, title, content, eventId);
        }
    }

    // ------------------------------------------------------------------ 运营审核

    /**
     * 运营后台分页查询全部活动，可按状态筛选、按标题模糊搜索，按创建时间倒序。
     *
     * @param status  活动状态筛选，可为空
     * @param keyword 标题关键词，可为空
     * @param page    页码（从 1 开始）
     * @param size    每页条数
     * @return 活动列表分页结果
     */
    public PageResult<EventListItem> listAllForAdmin(String status, String keyword, int page, int size) {
        LambdaQueryWrapper<Event> qw = new LambdaQueryWrapper<Event>()
                .eq(status != null && !status.isBlank(), Event::getStatus, status)
                .like(keyword != null && !keyword.isBlank(), Event::getTitle, keyword == null ? "" : keyword.strip())
                .orderByDesc(Event::getCreatedAt).orderByDesc(Event::getId);
        Page<Event> p = eventMapper.selectPage(new Page<>(page, size), qw);
        List<EventListItem> items = p.getRecords().stream().map(this::buildListItem).toList();
        return new PageResult<>(items, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /**
     * 运营审核活动（仅 PENDING_REVIEW 状态可审核）：
     * <ul>
     *   <li>通过：状态置为 PUBLISHED 并记录发布时间，通知组织者；提交后失效公开缓存并把活动 ID 加入布隆过滤器；</li>
     *   <li>驳回：必须填写原因，状态置为 REJECTED 并保存原因，通知组织者。</li>
     * </ul>
     *
     * @param adminId 当前管理员用户 ID
     * @param eventId 活动 ID
     * @param req     审核请求（是否通过、驳回原因）
     * @return 审核后的活动详情视图
     * @throws BizException 活动不存在、状态不是待审核或驳回未填原因时抛出
     */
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
        // 审核结果会影响公开可见性：提交后失效详情正 / 负缓存与分类字典
        evictPublicEventCaches(eventId);
        if (Boolean.TRUE.equals(req.approved())) {
            // 审核通过是活动重新进入公开集合的入口，即时加入布隆过滤器
            cacheFacade.addToBloom(cacheRules.eventDetail, eventId);
        }
        return buildDetail(event);
    }

    /**
     * 运营管理员下架已发布活动：状态置为 OFFLINE，通知已确认报名用户与活动组织者，并失效公开缓存。
     *
     * @param eventId 活动 ID
     * @return 下架后的活动详情视图
     * @throws BizException 活动不存在或不是已发布状态时抛出
     */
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
        // 可报名条件：活动已发布、场次与票种均 ACTIVE、未过报名截止与开场时间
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

    /**
     * 查询活动并校验归属：活动不存在返回 404，不属于当前组织者返回 403。
     *
     * @param organizerId 当前组织者用户 ID
     * @param eventId     活动 ID
     * @return 活动实体
     * @throws BizException 活动不存在返回 NOT_FOUND；不属于当前组织者返回 FORBIDDEN
     */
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

    /**
     * 将场次实体组装为场次视图：补充场地名称 / 位置 / 容量以及该场次下的全部票种。
     *
     * @param session 场次实体
     * @return 场次视图
     */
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

    /**
     * 组装活动列表项视图：补充组织者昵称 / 组织名称，并汇总场次最早开始 / 最晚结束时间、
     * 最低票价、总名额与剩余名额、场次数量。不参与读缓存，实时反映数据库数据。
     *
     * @param e 活动实体
     * @return 活动列表项视图
     */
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

    /**
     * 组装活动详情视图：补充组织者昵称 / 组织名称 / 联系方式，以及按开始时间排序的全部场次视图。
     * 该结果是公开详情读缓存所缓存的整份 JSON。
     *
     * @param e 活动实体
     * @return 活动详情视图
     */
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

    /**
     * 去除首尾空白；空白字符串转成 null。
     */
    private static String blankToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip();
        return t.isEmpty() ? null : t;
    }
}
