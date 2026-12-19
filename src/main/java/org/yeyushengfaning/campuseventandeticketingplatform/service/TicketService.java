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

    /**
     * 查询当前核验员被分配的场次列表（仅包含 staff_assignments 中分配给本人的场次），
     * 附带每个场次的已确认报名数与已核验数，按场次开始时间升序排列。
     *
     * @param verifierId 当前核验员用户 ID
     * @return 被分配场次视图列表（分配记录对应的场次已删除时跳过）
     */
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
            // 进度：已确认报名数为分母，已核验数为分子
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

    /**
     * 现场核验电子票：校验核验员场次权限 → 解析二维码 / 读取手动票号 → 校验票存在、属于本场次且未作废 →
     * 原子条件更新票状态为 USED → 写入唯一核验记录，返回核验成功信息。
     * 重复核验返回 1006 与首次核验时间且不覆盖首次记录；已作废票返回 1007；非本场次返回 1008。
     *
     * @param verifierId 当前核验员用户 ID
     * @param req        核验请求（场次 ID、二维码内容或手动票号、设备信息）
     * @return 核验成功结果（持票人姓名 / 学号脱敏）
     * @throws BizException 场次不存在、未分配该场次、票无效、非本场次、重复核验等情况
     */
    @Transactional
    public CheckinResult checkin(Long verifierId, CheckinRequest req) {
        EventSession session = sessionMapper.selectById(req.sessionId());
        if (session == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        // 权限校验：当前核验员必须被分配到该场次
        long assigned = staffAssignmentMapper.selectCount(new LambdaQueryWrapper<StaffAssignment>()
                .eq(StaffAssignment::getVerifierId, verifierId)
                .eq(StaffAssignment::getSessionId, session.getId()));
        if (assigned == 0) {
            throw new BizException(ErrorCode.FORBIDDEN, "你未被分配到该场次，无法核验");
        }

        // 优先解析扫码二维码（校验 HMAC 签名），否则使用手动票号兜底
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
        // 票属于其他场次：返回实际所属活动与场次时间，不泄露持票人信息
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
        // 原子条件更新：只有状态仍为 VALID 的票才能置为 USED，防止并发重复核验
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
            // checkin_records.ticket_id 唯一索引兜底，并发下仍只保留首次核验记录
            throw alreadyCheckedIn(ticket, null);
        }
        return buildResult(session, ticket, now, null, "SUCCESS", "核验成功，请入场");
    }

    /**
     * 构造「重复核验」异常：携带首次核验时间，便于前端展示且不覆盖原核验记录。
     *
     * @param ticket 当前电子票
     * @param record 已查到的核验记录，为空时从数据库按票 ID 查询
     * @return 错误码为 ALREADY_CHECKED_IN 的业务异常
     */
    private BizException alreadyCheckedIn(Ticket ticket, CheckinRecord record) {
        CheckinRecord existing = record != null ? record : checkinRecordMapper.selectByTicketIdForUpdate(ticket.getId());
        // 首次核验时间优先取核验记录，其次取电子票上的 checkedInAt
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

    /**
     * 组装核验成功结果：关联活动、场地、票种、持票人（姓名 / 学号脱敏）与订单金额。
     *
     * @param session          场次实体
     * @param ticket           电子票实体
     * @param checkedInAt      本次核验时间
     * @param firstCheckedInAt 首次核验时间（成功场景为 null）
     * @param result           结果码（成功为 SUCCESS）
     * @param message          结果提示文案
     * @return 核验结果视图
     */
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
                // 只有已支付订单才展示实付金额
                order != null && Enums.OrderStatus.PAID.name().equals(order.getStatus()) ? order.getAmount() : null,
                checkedInAt, firstCheckedInAt);
    }
}
