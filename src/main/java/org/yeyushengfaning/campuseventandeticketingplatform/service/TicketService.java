package org.yeyushengfaning.campuseventandeticketingplatform.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.CheckinRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.CheckinResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.VerifierSessionView;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.CheckinRecord;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Event;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.EventSession;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.OrderEntity;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.StaffAssignment;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Ticket;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.TicketType;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.User;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Venue;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.CheckinRecordMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventSessionMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.OrderMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.RegistrationMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.StaffAssignmentMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.TicketMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.TicketTypeMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.UserMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.VenueMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.util.JsonUtil;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 电子票核验：核验员只能核验被分配的场次；同一张票只能成功核验一次，重复核验不覆盖首次记录。
 */
@Service
@RequiredArgsConstructor
public class TicketService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final StaffAssignmentMapper staffAssignmentMapper;
    private final EventSessionMapper sessionMapper;
    private final EventMapper eventMapper;
    private final VenueMapper venueMapper;
    private final TicketMapper ticketMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final CheckinRecordMapper checkinRecordMapper;
    private final RegistrationMapper registrationMapper;
    private final OrderMapper orderMapper;
    private final UserMapper userMapper;
    private final QrCodeService qrCodeService;

    public List<VerifierSessionView> listAssignedSessions(Long verifierId) {
        List<StaffAssignment> assignments = staffAssignmentMapper.selectList(
                new LambdaQueryWrapper<StaffAssignment>().eq(StaffAssignment::getVerifierId, verifierId));
        List<VerifierSessionView> views = new ArrayList<>();
        for (StaffAssignment a : assignments) {
            EventSession session = sessionMapper.selectById(a.getSessionId());
            if (session == null) {
                continue;
            }
            Event event = eventMapper.selectById(session.getEventId());
            Venue venue = session.getVenueId() != null ? venueMapper.selectById(session.getVenueId()) : null;
            long confirmed = registrationMapper.countConfirmedBySession(session.getId());
            long checkedIn = checkinRecordMapper.countBySession(session.getId());
            views.add(new VerifierSessionView(a.getId(), session.getId(),
                    session.getEventId(), event != null ? event.getTitle() : null,
                    event != null ? event.getCategory() : null,
                    session.getVenueId(), venue != null ? venue.getName() : null,
                    venue != null ? venue.getLocation() : null,
                    session.getStartTime(), session.getEndTime(), confirmed, checkedIn));
        }
        views.sort(Comparator.comparing(VerifierSessionView::startTime, Comparator.nullsLast(Comparator.naturalOrder())));
        return views;
    }

    @Transactional
    public CheckinResult checkin(Long verifierId, CheckinRequest req) {
        EventSession session = sessionMapper.selectById(req.sessionId());
        if (session == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        long assigned = staffAssignmentMapper.selectCount(new LambdaQueryWrapper<StaffAssignment>()
                .eq(StaffAssignment::getVerifierId, verifierId)
                .eq(StaffAssignment::getSessionId, session.getId()));
        if (assigned == 0) {
            throw new BizException(ErrorCode.FORBIDDEN, "你未被分配到该场次，无法核验");
        }

        String ticketNo;
        if (req.qrContent() != null && !req.qrContent().isBlank()) {
            ticketNo = qrCodeService.verifyAndExtractTicketNo(req.qrContent());
        } else if (req.ticketNo() != null && !req.ticketNo().isBlank()) {
            ticketNo = req.ticketNo().strip();
        } else {
            throw new BizException(ErrorCode.BAD_REQUEST, "请扫描电子票二维码或输入票号");
        }

        Ticket ticket = ticketMapper.selectOne(new LambdaQueryWrapper<Ticket>().eq(Ticket::getTicketNo, ticketNo));
        if (ticket == null) {
            throw new BizException(ErrorCode.TICKET_INVALID, "无效票：票号不存在");
        }
        if (!ticket.getSessionId().equals(session.getId())) {
            EventSession realSession = sessionMapper.selectById(ticket.getSessionId());
            Event realEvent = ticket.getEventId() != null ? eventMapper.selectById(ticket.getEventId()) : null;
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("result", "WRONG_SESSION");
            data.put("ticketNo", ticketNo);
            data.put("ticketEventId", ticket.getEventId());
            data.put("ticketEventTitle", realEvent != null ? realEvent.getTitle() : null);
            data.put("ticketSessionStartTime", realSession != null ? realSession.getStartTime().format(TIME_FMT) : null);
            throw new BizException(ErrorCode.WRONG_SESSION,
                    "非本场次门票：该票属于「" + (realEvent != null ? realEvent.getTitle() : "其他活动") + "」，不能在本场次核验", data);
        }
        if (Enums.TicketStatus.VOID.name().equals(ticket.getStatus())) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("result", "VOID");
            data.put("ticketNo", ticketNo);
            throw new BizException(ErrorCode.TICKET_INVALID, "门票已退票或已作废，无法入场", data);
        }
        LocalDateTime now = LocalDateTime.now();
        int marked = ticketMapper.markUsed(ticket.getId(), now);
        if (marked == 0) {
            Ticket fresh = ticketMapper.selectByIdForUpdate(ticket.getId());
            if (fresh != null && Enums.TicketStatus.USED.name().equals(fresh.getStatus())) {
                throw alreadyCheckedIn(fresh, null);
            }
            throw new BizException(ErrorCode.TICKET_INVALID, "门票状态异常，无法核验");
        }
        CheckinRecord record = new CheckinRecord();
        record.setTicketId(ticket.getId());
        record.setTicketNo(ticket.getTicketNo());
        record.setEventId(ticket.getEventId());
        record.setSessionId(ticket.getSessionId());
        record.setVerifierId(verifierId);
        record.setDeviceInfo(req.deviceInfo() == null ? null : JsonUtil.truncate(req.deviceInfo().strip(), 250));
        record.setCheckedInAt(now);
        try {
            checkinRecordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            throw alreadyCheckedIn(ticket, null);
        }
        return buildResult(session, ticket, now, null, "SUCCESS", "核验成功，请入场");
    }

    private BizException alreadyCheckedIn(Ticket ticket, CheckinRecord record) {
        CheckinRecord existing = record != null ? record : checkinRecordMapper.selectByTicketIdForUpdate(ticket.getId());
        LocalDateTime first = existing != null ? existing.getCheckedInAt()
                : (ticket.getCheckedInAt() != null ? ticket.getCheckedInAt() : null);
        String timeText = first != null ? first.format(TIME_FMT) : "未知时间";
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("result", "ALREADY_CHECKED_IN");
        data.put("ticketNo", ticket.getTicketNo());
        data.put("firstCheckedInAt", first != null ? first.toString() : null);
        data.put("message", "该票已核验，不能重复入场（首次核验时间 " + timeText + "）");
        return new BizException(ErrorCode.ALREADY_CHECKED_IN, "该票已核验，不能重复入场（首次核验时间 " + timeText + "）", data);
    }

    private CheckinResult buildResult(EventSession session, Ticket ticket, LocalDateTime checkedInAt,
                                      LocalDateTime firstCheckedInAt, String result, String message) {
        Event event = eventMapper.selectById(ticket.getEventId());
        Venue venue = session.getVenueId() != null ? venueMapper.selectById(session.getVenueId()) : null;
        TicketType ticketType = ticket.getTicketTypeId() != null ? ticketTypeMapper.selectById(ticket.getTicketTypeId()) : null;
        User user = ticket.getUserId() != null ? userMapper.selectById(ticket.getUserId()) : null;
        OrderEntity order = ticket.getRegistrationId() != null
                ? orderMapper.selectOne(new LambdaQueryWrapper<OrderEntity>().eq(OrderEntity::getRegistrationId, ticket.getRegistrationId()))
                : null;
        String displayName = user != null && user.getNickname() != null ? user.getNickname() : "同学";
        return new CheckinResult(result, message, ticket.getTicketNo(), ticket.getId(), ticket.getEventId(),
                event != null ? event.getTitle() : null, session.getId(), session.getVenueId(),
                venue != null ? venue.getName() : null, session.getStartTime(),
                ticketType != null ? ticketType.getName() : null,
                JsonUtil.maskName(displayName) + (user != null && user.getStudentNo() != null ? " (" + JsonUtil.maskStudentNo(user.getStudentNo()) + ")" : ""),
                order != null ? order.getId() : null,
                order != null && Enums.OrderStatus.PAID.name().equals(order.getStatus()) ? order.getAmount() : null,
                checkedInAt, firstCheckedInAt);
    }
}
