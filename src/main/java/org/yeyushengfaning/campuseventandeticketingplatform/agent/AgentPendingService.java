package org.yeyushengfaning.campuseventandeticketingplatform.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.ConfirmResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AgentDtos.PendingActionView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.OperationResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegisterRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegisterResult;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.AgentPendingAction;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Event;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.EventSession;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.TicketType;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Venue;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.AgentPendingActionMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventSessionMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.TicketTypeMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.VenueMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.service.RegistrationService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.RegistrationService.RegistrationPrecheck;
import org.yeyushengfaning.campuseventandeticketingplatform.util.JsonUtil;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 智能体待确认报名操作：两阶段确认。
 * 第一阶段（对话中）只生成待确认摘要并落库；第二阶段（用户显式确认）才在锁保护下真正执行报名。
 */
@Service
@RequiredArgsConstructor
public class AgentPendingService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int EXPIRE_MINUTES = 10;

    private final AgentPendingActionMapper pendingActionMapper;
    private final EventMapper eventMapper;
    private final EventSessionMapper sessionMapper;
    private final VenueMapper venueMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final RegistrationService registrationService;
    private final TransactionTemplate transactionTemplate;

    public PendingActionView createPendingAction(Long userId, Long conversationId,
                                                 Long eventId, Long sessionId, Long ticketTypeId) {
        RegistrationPrecheck pre = registrationService.precheck(userId, sessionId, ticketTypeId);
        if (eventId == null || !eventId.equals(pre.eventId())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "所选场次不属于指定活动");
        }
        if (pre.soldOut()) {
            throw new BizException(ErrorCode.SOLD_OUT, "该票种名额已满，可以加入候补队列等待名额释放");
        }
        LocalDateTime now = LocalDateTime.now();
        List<AgentPendingAction> existing = pendingActionMapper.selectList(new LambdaQueryWrapper<AgentPendingAction>()
                .eq(AgentPendingAction::getUserId, userId)
                .eq(AgentPendingAction::getTicketTypeId, ticketTypeId)
                .eq(AgentPendingAction::getStatus, Enums.PendingActionStatus.PENDING.name())
                .gt(AgentPendingAction::getExpiresAt, now)
                .orderByDesc(AgentPendingAction::getId));
        if (!existing.isEmpty()) {
            return toView(existing.get(0));
        }

        String summaryJson = "{"
                + "\"eventId\":" + pre.eventId()
                + ",\"eventTitle\":" + JsonUtil.quote(pre.eventTitle())
                + ",\"sessionId\":" + pre.sessionId()
                + ",\"venueName\":" + JsonUtil.quote(pre.venueName() == null ? "" : pre.venueName())
                + ",\"startTime\":" + JsonUtil.quote(pre.startTime().format(TIME_FMT))
                + ",\"endTime\":" + JsonUtil.quote(pre.endTime().format(TIME_FMT))
                + ",\"ticketTypeId\":" + pre.ticketTypeId()
                + ",\"ticketTypeName\":" + JsonUtil.quote(pre.ticketTypeName())
                + ",\"kind\":" + JsonUtil.quote(pre.kind())
                + ",\"price\":" + pre.price().toPlainString()
                + ",\"remainingQuota\":" + pre.remainingQuota()
                + ",\"maxPerUser\":" + pre.maxPerUser()
                + "}";
        AgentPendingAction action = new AgentPendingAction();
        action.setConversationId(conversationId);
        action.setUserId(userId);
        action.setEventId(eventId);
        action.setSessionId(sessionId);
        action.setTicketTypeId(ticketTypeId);
        action.setSummaryJson(summaryJson);
        action.setStatus(Enums.PendingActionStatus.PENDING.name());
        action.setExpiresAt(now.plusMinutes(EXPIRE_MINUTES));
        action.setCreatedAt(now);
        action.setUpdatedAt(now);
        pendingActionMapper.insert(action);
        return toView(action);
    }

    public List<PendingActionView> listPending(Long userId) {
        LocalDateTime now = LocalDateTime.now();
        return pendingActionMapper.selectList(new LambdaQueryWrapper<AgentPendingAction>()
                        .eq(AgentPendingAction::getUserId, userId)
                        .eq(AgentPendingAction::getStatus, Enums.PendingActionStatus.PENDING.name())
                        .gt(AgentPendingAction::getExpiresAt, now)
                        .orderByDesc(AgentPendingAction::getId))
                .stream().map(this::toView).toList();
    }

    public ConfirmResult confirm(Long userId, Long pendingActionId) {
        AtomicBoolean expired = new AtomicBoolean(false);
        ConfirmResult result = transactionTemplate.execute(status -> {
            AgentPendingAction action = pendingActionMapper.selectByIdForUpdate(pendingActionId);
            if (action == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "待确认操作不存在");
            }
            if (!action.getUserId().equals(userId)) {
                throw new BizException(ErrorCode.FORBIDDEN, "无权操作他人的待确认报名");
            }
            LocalDateTime now = LocalDateTime.now();
            if (Enums.PendingActionStatus.CONFIRMED.name().equals(action.getStatus())) {
                RegisterResult replay = registrationService.resultForRegistration(action.getRegistrationId(),
                        "该报名已确认，返回原确认结果");
                return toConfirmResult(action.getId(), replay);
            }
            if (Enums.PendingActionStatus.CANCELLED.name().equals(action.getStatus())) {
                throw new BizException(ErrorCode.PENDING_PROCESSED, "该待确认报名已取消，请重新发起");
            }
            if (Enums.PendingActionStatus.EXPIRED.name().equals(action.getStatus())) {
                throw new BizException(ErrorCode.PENDING_EXPIRED);
            }
            if (!Enums.PendingActionStatus.PENDING.name().equals(action.getStatus())) {
                throw new BizException(ErrorCode.PENDING_PROCESSED);
            }
            if (now.isAfter(action.getExpiresAt())) {
                action.setStatus(Enums.PendingActionStatus.EXPIRED.name());
                action.setUpdatedAt(now);
                pendingActionMapper.updateById(action);
                expired.set(true);
                return null;
            }
            RegisterResult r = registrationService.register(userId,
                    new RegisterRequest(action.getSessionId(), action.getTicketTypeId(), "AGENT-" + action.getId()));
            action.setStatus(Enums.PendingActionStatus.CONFIRMED.name());
            action.setRegistrationId(r.registrationId());
            action.setUpdatedAt(LocalDateTime.now());
            pendingActionMapper.updateById(action);
            return toConfirmResult(action.getId(), r);
        });
        if (expired.get()) {
            throw new BizException(ErrorCode.PENDING_EXPIRED);
        }
        return result;
    }

    public OperationResult cancel(Long userId, Long pendingActionId) {
        AtomicBoolean expired = new AtomicBoolean(false);
        transactionTemplate.executeWithoutResult(status -> {
            AgentPendingAction action = pendingActionMapper.selectByIdForUpdate(pendingActionId);
            if (action == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "待确认操作不存在");
            }
            if (!action.getUserId().equals(userId)) {
                throw new BizException(ErrorCode.FORBIDDEN, "无权操作他人的待确认报名");
            }
            if (Enums.PendingActionStatus.CONFIRMED.name().equals(action.getStatus())) {
                throw new BizException(ErrorCode.PENDING_PROCESSED, "该确认已处理为报名，无法取消");
            }
            if (Enums.PendingActionStatus.CANCELLED.name().equals(action.getStatus())) {
                return;
            }
            LocalDateTime now = LocalDateTime.now();
            if (Enums.PendingActionStatus.EXPIRED.name().equals(action.getStatus()) || now.isAfter(action.getExpiresAt())) {
                if (!Enums.PendingActionStatus.EXPIRED.name().equals(action.getStatus())) {
                    action.setStatus(Enums.PendingActionStatus.EXPIRED.name());
                    action.setUpdatedAt(now);
                    pendingActionMapper.updateById(action);
                }
                expired.set(true);
                return;
            }
            action.setStatus(Enums.PendingActionStatus.CANCELLED.name());
            action.setUpdatedAt(now);
            pendingActionMapper.updateById(action);
        });
        if (expired.get()) {
            throw new BizException(ErrorCode.PENDING_EXPIRED);
        }
        return new OperationResult("CANCELLED", "已取消该待确认报名");
    }

    /**
     * 定时清理过期未处理的待确认操作，返回清理数量。
     */
    public int expireOverdue() {
        int count = 0;
        List<AgentPendingAction> overdue = pendingActionMapper.selectList(new LambdaQueryWrapper<AgentPendingAction>()
                .eq(AgentPendingAction::getStatus, Enums.PendingActionStatus.PENDING.name())
                .le(AgentPendingAction::getExpiresAt, LocalDateTime.now()));
        for (AgentPendingAction action : overdue) {
            action.setStatus(Enums.PendingActionStatus.EXPIRED.name());
            action.setUpdatedAt(LocalDateTime.now());
            count += pendingActionMapper.updateById(action) > 0 ? 1 : 0;
        }
        return count;
    }

    public PendingActionView getViewForUser(Long userId, Long pendingActionId) {
        AgentPendingAction action = pendingActionMapper.selectById(pendingActionId);
        if (action == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "待确认操作不存在");
        }
        if (!action.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权查看他人的待确认报名");
        }
        return toView(action);
    }

    public PendingActionView getView(Long pendingActionId) {
        AgentPendingAction action = pendingActionMapper.selectById(pendingActionId);
        return action == null ? null : toView(action);
    }

    public PendingActionView toView(AgentPendingAction action) {
        Event event = eventMapper.selectById(action.getEventId());
        EventSession session = sessionMapper.selectById(action.getSessionId());
        Venue venue = session != null && session.getVenueId() != null ? venueMapper.selectById(session.getVenueId()) : null;
        TicketType type = ticketTypeMapper.selectById(action.getTicketTypeId());
        String status = action.getStatus();
        if (Enums.PendingActionStatus.PENDING.name().equals(status)
                && action.getExpiresAt() != null && LocalDateTime.now().isAfter(action.getExpiresAt())) {
            status = Enums.PendingActionStatus.EXPIRED.name();
        }
        return new PendingActionView(action.getId(), action.getConversationId(), action.getEventId(),
                event != null ? event.getTitle() : null, action.getSessionId(),
                venue != null ? venue.getName() : null,
                session != null ? session.getStartTime() : null, session != null ? session.getEndTime() : null,
                action.getTicketTypeId(), type != null ? type.getName() : null,
                type != null ? type.getKind() : null, type != null ? type.getPrice() : null,
                type != null ? type.getRemainingQuota() : null, action.getSummaryJson(), status,
                action.getExpiresAt());
    }

    private ConfirmResult toConfirmResult(Long actionId, RegisterResult r) {
        return new ConfirmResult(actionId, "CONFIRMED", r.registrationId(), r.registrationNo(), r.status(),
                r.ticketNo(), r.orderNo(), r.orderStatus(), r.orderAmount(), r.orderExpireAt(),
                r.qrContent(), r.qrImageBase64(), r.message());
    }
}
