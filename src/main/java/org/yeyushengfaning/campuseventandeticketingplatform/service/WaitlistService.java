package org.yeyushengfaning.campuseventandeticketingplatform.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.OperationResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.WaitlistRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.WaitlistResult;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Event;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.EventSession;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Registration;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.TicketType;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.WaitlistEntry;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventSessionMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.RegistrationMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.TicketTypeMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.WaitlistEntryMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.util.NoGenerator;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 候补队列：满额加入、按顺序排队、名额释放时通知队首（不预留名额，先到先得）。
 */
@Service
@RequiredArgsConstructor
public class WaitlistService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final WaitlistEntryMapper waitlistEntryMapper;
    private final RegistrationMapper registrationMapper;
    private final EventSessionMapper sessionMapper;
    private final EventMapper eventMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final NotificationService notificationService;

    /**
     * 加入候补队列：校验场次 / 票种有效、活动已发布、未过报名截止与开场时间、票种确实满额，
     * 且用户没有该场次的有效报名和该票种的有效候补；随后写入一条 WAITLISTED 报名记录与候补记录，
     * 计算排队位置并发送「已加入候补队列」站内通知。
     *
     * @param userId 当前用户 ID
     * @param req    候补请求（场次 ID、票种 ID）
     * @return 候补记录 ID、报名 ID 与排队位置
     * @throws BizException 场次 / 票种不存在、活动不可报名、已过截止、尚有余票（1016）、重复报名（1002）或已在候补中（1017）
     */
    @Transactional
    public WaitlistResult join(Long userId, WaitlistRequest req) {
        EventSession session = sessionMapper.selectById(req.sessionId());
        if (session == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        TicketType ticketType = ticketTypeMapper.selectById(req.ticketTypeId());
        if (ticketType == null || !ticketType.getSessionId().equals(session.getId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "票种不存在或不属于该场次");
        }
        Event event = eventMapper.selectById(session.getEventId());
        if (event == null || !Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.EVENT_NOT_AVAILABLE);
        }
        LocalDateTime now = LocalDateTime.now();
        // 场次必须 ACTIVE、未过报名截止时间、且尚未开场
        if (!"ACTIVE".equals(session.getStatus()) || !now.isBefore(session.getRegistrationDeadline())
                || !now.isBefore(session.getStartTime())) {
            throw new BizException(ErrorCode.DEADLINE_PASSED);
        }
        if (!"ACTIVE".equals(ticketType.getStatus())) {
            throw new BizException(ErrorCode.EVENT_NOT_AVAILABLE, "票种已停用");
        }
        // 只有真正满额时才允许候补；还有余票应直接报名
        if (ticketType.getRemainingQuota() > 0) {
            throw new BizException(ErrorCode.WAITLIST_NOT_NEEDED);
        }
        long activeRegs = registrationMapper.selectCount(new LambdaQueryWrapper<Registration>()
                .eq(Registration::getUserId, userId)
                .eq(Registration::getSessionId, session.getId())
                .in(Registration::getStatus, Enums.RegistrationStatus.CONFIRMED.name(),
                        Enums.RegistrationStatus.PENDING_PAYMENT.name()));
        if (activeRegs > 0) {
            throw new BizException(ErrorCode.DUPLICATE_REGISTRATION);
        }
        // 同一票种只允许一条排队中 / 已通知的有效候补
        long activeWait = waitlistEntryMapper.selectCount(new LambdaQueryWrapper<WaitlistEntry>()
                .eq(WaitlistEntry::getTicketTypeId, ticketType.getId())
                .eq(WaitlistEntry::getUserId, userId)
                .in(WaitlistEntry::getStatus, Enums.WaitlistStatus.WAITING.name(), Enums.WaitlistStatus.NOTIFIED.name()));
        if (activeWait > 0) {
            throw new BizException(ErrorCode.ALREADY_WAITLISTED);
        }

        Registration reg = new Registration();
        reg.setRegistrationNo(NoGenerator.registrationNo());
        reg.setUserId(userId);
        reg.setEventId(event.getId());
        reg.setSessionId(session.getId());
        reg.setTicketTypeId(ticketType.getId());
        reg.setStatus(Enums.RegistrationStatus.WAITLISTED.name());
        reg.setCreatedAt(now);
        reg.setUpdatedAt(now);
        registrationMapper.insert(reg);

        WaitlistEntry entry = new WaitlistEntry();
        entry.setSessionId(session.getId());
        entry.setTicketTypeId(ticketType.getId());
        entry.setUserId(userId);
        entry.setRegistrationId(reg.getId());
        entry.setStatus(Enums.WaitlistStatus.WAITING.name());
        entry.setCreatedAt(now);
        entry.setUpdatedAt(now);
        try {
            waitlistEntryMapper.insert(entry);
        } catch (DuplicateKeyException e) {
            // 生成列唯一索引（同一用户同一票种仅一条有效候补）在并发下兜底
            throw new BizException(ErrorCode.ALREADY_WAITLISTED);
        }
        // 排队位置 = 排在自己前面的候补数 + 1
        long position = waitlistEntryMapper.countAhead(ticketType.getId(), entry.getId()) + 1;
        notificationService.send(userId, Enums.NotificationType.WAITLIST_JOINED, "已加入候补队列",
                "你已加入「" + event.getTitle() + "」（" + session.getStartTime().format(TIME_FMT) + "）「"
                        + ticketType.getName() + "」的候补队列，当前排在第 " + position
                        + " 位。有名额释放时系统会发站内消息通知你，届时请尽快报名，先到先得。", entry.getId());
        return new WaitlistResult(entry.getId(), reg.getId(), ticketType.getId(), position,
                Enums.WaitlistStatus.WAITING.name(), "已加入候补队列，当前排在第 " + position + " 位");
    }

    /**
     * 名额释放时通知队首候补者。返回是否成功通知到人。
     */
    public boolean notifyNext(Long ticketTypeId) {
        WaitlistEntry first = waitlistEntryMapper.selectFirstWaiting(ticketTypeId);
        if (first == null) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        // 条件更新：只有仍处于 WAITING 的队首才能变为 NOTIFIED，避免并发重复通知
        int updated = waitlistEntryMapper.update(null, new LambdaUpdateWrapper<WaitlistEntry>()
                .eq(WaitlistEntry::getId, first.getId())
                .eq(WaitlistEntry::getStatus, Enums.WaitlistStatus.WAITING.name())
                .set(WaitlistEntry::getStatus, Enums.WaitlistStatus.NOTIFIED.name())
                .set(WaitlistEntry::getNotifiedAt, now)
                .set(WaitlistEntry::getUpdatedAt, now));
        if (updated == 0) {
            return false;
        }
        EventSession session = sessionMapper.selectById(first.getSessionId());
        Event event = session == null ? null : eventMapper.selectById(session.getEventId());
        TicketType ticketType = ticketTypeMapper.selectById(first.getTicketTypeId());
        String eventTitle = event != null ? event.getTitle() : "活动";
        String typeName = ticketType != null ? ticketType.getName() : "票种";
        String time = session != null ? session.getStartTime().format(TIME_FMT) : "";
        notificationService.send(first.getUserId(), Enums.NotificationType.WAITLIST_AVAILABLE, "候补名额已释放",
                "你候补的「" + eventTitle + "」（" + time + "）「" + typeName
                        + "」已有名额释放，请尽快在活动详情页重新报名，先到先得。", first.getId());
        return true;
    }

    /**
     * 名额增加或释放多个名额时，依次通知多个队首候补者。
     */
    public int notifyUpTo(Long ticketTypeId, int count) {
        int notified = 0;
        for (int i = 0; i < count; i++) {
            if (!notifyNext(ticketTypeId)) {
                break;
            }
            notified++;
        }
        return notified;
    }

    /** 查询某条候补报名（状态 WAITLISTED）对应的候补记录 id，供前端取消候补使用。 */
    public Long findEntryIdByRegistration(Long registrationId) {
        if (registrationId == null) {
            return null;
        }
        WaitlistEntry e = waitlistEntryMapper.selectOne(new LambdaQueryWrapper<WaitlistEntry>()
                .eq(WaitlistEntry::getRegistrationId, registrationId)
                .orderByDesc(WaitlistEntry::getId)
                .last("LIMIT 1"));
        return e != null ? e.getId() : null;
    }

    /**
     * 取消候补：仅 WAITING / NOTIFIED 状态可取消；同时把关联的 WAITLISTED 报名置为 CANCELLED。
     * 跨用户取消按「候补记录不存在」处理（404），不泄露存在性。
     *
     * @param userId  当前用户 ID
     * @param entryId 候补记录 ID
     * @return 操作结果（状态 CANCELLED）
     * @throws BizException 记录不存在返回 NOT_FOUND；状态不允许取消或并发冲突返回 CONFLICT
     */
    @Transactional
    public OperationResult cancel(Long userId, Long entryId) {
        WaitlistEntry entry = waitlistEntryMapper.selectById(entryId);
        if (entry == null || !entry.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "候补记录不存在");
        }
        if (!Enums.WaitlistStatus.WAITING.name().equals(entry.getStatus())
                && !Enums.WaitlistStatus.NOTIFIED.name().equals(entry.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "当前候补状态不可取消");
        }
        LocalDateTime now = LocalDateTime.now();
        // 条件更新保证并发下只取消一次
        int updated = waitlistEntryMapper.update(null, new LambdaUpdateWrapper<WaitlistEntry>()
                .eq(WaitlistEntry::getId, entryId)
                .in(WaitlistEntry::getStatus, Enums.WaitlistStatus.WAITING.name(), Enums.WaitlistStatus.NOTIFIED.name())
                .set(WaitlistEntry::getStatus, Enums.WaitlistStatus.CANCELLED.name())
                .set(WaitlistEntry::getUpdatedAt, now));
        if (updated == 0) {
            throw new BizException(ErrorCode.CONFLICT, "当前候补状态不可取消");
        }
        if (entry.getRegistrationId() != null) {
            registrationMapper.update(null, new LambdaUpdateWrapper<Registration>()
                    .eq(Registration::getId, entry.getRegistrationId())
                    .eq(Registration::getStatus, Enums.RegistrationStatus.WAITLISTED.name())
                    .set(Registration::getStatus, Enums.RegistrationStatus.CANCELLED.name())
                    .set(Registration::getCancelledAt, now)
                    .set(Registration::getUpdatedAt, now));
        }
        return new OperationResult("CANCELLED", "已取消候补");
    }

    /**
     * 报名成功（含免费票报名成功、付费票支付成功）后，将当前用户在该票种/场次下的候补记录标记为已兑现，
     * 并取消其在该场次其他票种的候补，避免重复占位。
     */
    public void fulfillOnRegister(Long userId, Long sessionId, Long ticketTypeId, Long registrationId, LocalDateTime now) {
        // 找出该用户在同票种或同场次下的全部有效候补（WAITING / NOTIFIED）
        List<WaitlistEntry> activeEntries = waitlistEntryMapper.selectList(new LambdaQueryWrapper<WaitlistEntry>()
                .eq(WaitlistEntry::getUserId, userId)
                .in(WaitlistEntry::getStatus, Enums.WaitlistStatus.WAITING.name(), Enums.WaitlistStatus.NOTIFIED.name())
                .and(w -> w.eq(WaitlistEntry::getTicketTypeId, ticketTypeId).or().eq(WaitlistEntry::getSessionId, sessionId)));
        for (WaitlistEntry e : activeEntries) {
            boolean sameType = ticketTypeId.equals(e.getTicketTypeId());
            // 同票种候补标记 FULFILLED 并关联本次报名；其他票种候补直接取消
            waitlistEntryMapper.update(null, new LambdaUpdateWrapper<WaitlistEntry>()
                    .eq(WaitlistEntry::getId, e.getId())
                    .in(WaitlistEntry::getStatus, Enums.WaitlistStatus.WAITING.name(), Enums.WaitlistStatus.NOTIFIED.name())
                    .set(WaitlistEntry::getStatus, sameType
                            ? Enums.WaitlistStatus.FULFILLED.name() : Enums.WaitlistStatus.CANCELLED.name())
                    .set(sameType, WaitlistEntry::getRegistrationId, registrationId)
                    .set(WaitlistEntry::getUpdatedAt, now));
        }
        // 同场次下其他仍为 WAITLISTED 的报名记录一并取消
        registrationMapper.cancelWaitlistedByUserAndSession(userId, sessionId, now);
    }
}
