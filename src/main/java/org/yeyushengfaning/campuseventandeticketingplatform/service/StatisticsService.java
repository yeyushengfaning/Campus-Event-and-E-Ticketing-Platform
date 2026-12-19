package org.yeyushengfaning.campuseventandeticketingplatform.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.AdminOverviewView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.EventStatsView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.OrganizerRegistrationView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.SessionStatsView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeStatView;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Event;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.EventSession;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.OrderEntity;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Registration;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Ticket;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.TicketType;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.User;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Venue;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.CheckinRecordMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventSessionMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.OrderMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.RegistrationMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.TicketMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.TicketTypeMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.UserMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.VenueMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.util.JsonUtil;

import java.io.IOException;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 组织者统计、报名/签到名单、CSV 导出，运营总览。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StatisticsService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter TIME_FMT_SEC = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final RegistrationMapper registrationMapper;
    private final TicketMapper ticketMapper;
    private final EventMapper eventMapper;
    private final EventSessionMapper sessionMapper;
    private final VenueMapper venueMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final UserMapper userMapper;
    private final OrderMapper orderMapper;
    private final CheckinRecordMapper checkinRecordMapper;
    private final EventService eventService;

    public EventStatsView eventStats(Long organizerId, Long eventId) {
        Event event = eventService.getOwnedEvent(organizerId, eventId);
        List<EventSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<EventSession>()
                .eq(EventSession::getEventId, eventId).orderByAsc(EventSession::getStartTime));
        long confirmed = registrationMapper.countConfirmedByEvent(eventId);
        long checkedIn = checkinRecordMapper.countByEvent(eventId);
        double rate = confirmed == 0 ? 0.0 : Math.round(checkedIn * 1000.0 / confirmed) / 10.0;
        long waitlist = registrationMapper.countWaitlistByEvent(eventId);

        List<SessionStatsView> sessionStats = new ArrayList<>();
        List<TicketTypeStatView> typeStats = new ArrayList<>();
        int totalQuota = 0;
        int remaining = 0;
        for (EventSession s : sessions) {
            Venue venue = s.getVenueId() != null ? venueMapper.selectById(s.getVenueId()) : null;
            sessionStats.add(new SessionStatsView(s.getId(), s.getVenueId(), venue != null ? venue.getName() : null,
                    s.getStartTime(), s.getEndTime(),
                    registrationMapper.countConfirmedBySession(s.getId()), checkinRecordMapper.countBySession(s.getId())));
            List<TicketType> types = ticketTypeMapper.selectList(new LambdaQueryWrapper<TicketType>()
                    .eq(TicketType::getSessionId, s.getId()).orderByAsc(TicketType::getId));
            for (TicketType t : types) {
                long cnt = registrationMapper.selectCount(new LambdaQueryWrapper<Registration>()
                        .eq(Registration::getTicketTypeId, t.getId())
                        .eq(Registration::getStatus, Enums.RegistrationStatus.CONFIRMED.name()));
                typeStats.add(new TicketTypeStatView(t.getId(), t.getName(), t.getKind(), cnt,
                        t.getTotalQuota(), t.getRemainingQuota()));
                totalQuota += t.getTotalQuota() == null ? 0 : t.getTotalQuota();
                remaining += t.getRemainingQuota() == null ? 0 : Math.max(t.getRemainingQuota(), 0);
            }
        }
        return new EventStatsView(event.getId(), event.getTitle(), event.getStatus(), confirmed, checkedIn, rate,
                waitlist, totalQuota, remaining, sessionStats, typeStats);
    }

    public PageResult<OrganizerRegistrationView> listRegistrations(Long organizerId, Long eventId, String status,
                                                                   Long sessionId, int page, int size) {
        eventService.getOwnedEvent(organizerId, eventId);
        LambdaQueryWrapper<Registration> qw = new LambdaQueryWrapper<Registration>()
                .eq(Registration::getEventId, eventId)
                .eq(status != null && !status.isBlank(), Registration::getStatus, status)
                .eq(sessionId != null, Registration::getSessionId, sessionId)
                .orderByDesc(Registration::getCreatedAt).orderByDesc(Registration::getId);
        Page<Registration> p = registrationMapper.selectPage(new Page<>(page, size), qw);
        List<OrganizerRegistrationView> views = p.getRecords().stream().map(this::toOrganizerView).toList();
        return new PageResult<>(views, p.getTotal(), p.getCurrent(), p.getSize());
    }

    public void exportRegistrationsCsv(Long organizerId, Long eventId, HttpServletResponse response) {
        Event event = eventService.getOwnedEvent(organizerId, eventId);
        List<Registration> regs = registrationMapper.selectList(new LambdaQueryWrapper<Registration>()
                .eq(Registration::getEventId, eventId)
                .orderByAsc(Registration::getSessionId).orderByAsc(Registration::getId));
        response.setContentType("text/csv;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String filename = "event-" + eventId + "-registrations.csv";
        response.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"");
        try {
            PrintWriter writer = response.getWriter();
            writer.write('\uFEFF');
            writer.println(String.join(",",
                    "报名号", "姓名", "学号(脱敏)", "手机号(脱敏)", "场次时间", "场地", "票种", "票种类型",
                    "报名状态", "票号", "票状态", "核验时间", "订单号", "订单状态", "订单金额", "报名时间"));
            for (Registration reg : regs) {
                OrganizerRegistrationView v = toOrganizerView(reg);
                TicketType statType = ticketTypeMapper.selectById(reg.getTicketTypeId());
                String kindText = statType != null && Enums.TicketKind.PAID.name().equals(statType.getKind()) ? "付费票" : "免费票";
                String sessionTime = v.sessionStartTime() == null ? "" :
                        v.sessionStartTime().format(TIME_FMT) + "~" + (v.sessionEndTime() == null ? "" : v.sessionEndTime().format(TIME_FMT));
                writer.println(String.join(",",
                        csv(v.registrationNo()), csv(v.nickname()), csv(v.studentNoMasked()), csv(v.phoneMasked()),
                        csv(sessionTime), csv(v.venueName()), csv(v.ticketTypeName()), kindText,
                        csv(statusText(v.status())), csv(v.ticketNo()), csv(ticketStatusText(v.ticketStatus())),
                        v.checkedInAt() == null ? "" : v.checkedInAt().format(TIME_FMT_SEC),
                        csv(v.orderNo()), v.orderStatus() == null ? "" : v.orderStatus(),
                        v.orderAmount() == null ? "" : v.orderAmount().toPlainString(),
                        v.createdAt() == null ? "" : v.createdAt().format(TIME_FMT_SEC)));
            }
            writer.flush();
        } catch (IOException e) {
            log.error("导出报名名单失败 eventId={}", eventId, e);
        }
    }

    public AdminOverviewView adminOverview() {
        long userCount = userMapper.selectCount(null);
        long participant = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getRole, Enums.Role.PARTICIPANT.name()));
        long organizer = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getRole, Enums.Role.ORGANIZER.name()));
        long verifier = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getRole, Enums.Role.VERIFIER.name()));
        long events = eventMapper.selectCount(null);
        long published = eventMapper.selectCount(new LambdaQueryWrapper<Event>().eq(Event::getStatus, Enums.EventStatus.PUBLISHED.name()));
        long pending = eventMapper.selectCount(new LambdaQueryWrapper<Event>().eq(Event::getStatus, Enums.EventStatus.PENDING_REVIEW.name()));
        long regs = registrationMapper.selectCount(null);
        long checkedIn = checkinRecordMapper.selectCount(null);
        return new AdminOverviewView(userCount, participant, organizer, verifier, events, published, pending, regs, checkedIn);
    }

    private OrganizerRegistrationView toOrganizerView(Registration reg) {
        EventSession session = sessionMapper.selectById(reg.getSessionId());
        Venue venue = session != null && session.getVenueId() != null ? venueMapper.selectById(session.getVenueId()) : null;
        TicketType type = ticketTypeMapper.selectById(reg.getTicketTypeId());
        User user = userMapper.selectById(reg.getUserId());
        Ticket ticket = ticketMapper.selectOne(new LambdaQueryWrapper<Ticket>().eq(Ticket::getRegistrationId, reg.getId()));
        OrderEntity order = orderMapper.selectOne(new LambdaQueryWrapper<OrderEntity>().eq(OrderEntity::getRegistrationId, reg.getId()));
        return new OrganizerRegistrationView(reg.getId(), reg.getRegistrationNo(), reg.getEventId(), reg.getSessionId(),
                session != null ? session.getStartTime() : null, session != null ? session.getEndTime() : null,
                venue != null ? venue.getName() : null, reg.getTicketTypeId(), type != null ? type.getName() : null,
                reg.getUserId(), user != null ? user.getNickname() : null,
                user != null ? JsonUtil.maskStudentNo(user.getStudentNo()) : "",
                user != null ? JsonUtil.maskPhone(user.getPhone()) : "",
                reg.getStatus(), ticket != null ? ticket.getTicketNo() : null,
                ticket != null ? ticket.getStatus() : null, ticket != null ? ticket.getCheckedInAt() : null,
                order != null ? order.getOrderNo() : null, order != null ? order.getStatus() : null,
                order != null ? order.getAmount() : null, reg.getCreatedAt());
    }

    private static String statusText(String status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case "PENDING_PAYMENT" -> "待支付";
            case "CONFIRMED" -> "已确认";
            case "CANCELLED" -> "已取消";
            case "WAITLISTED" -> "候补中";
            case "EXPIRED" -> "已过期";
            case "REFUNDED" -> "已退票";
            default -> status;
        };
    }

    private static String ticketStatusText(String status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case "VALID" -> "有效";
            case "USED" -> "已核验";
            case "VOID" -> "已作废";
            default -> status;
        };
    }

    private static String csv(String s) {
        if (s == null) {
            return "";
        }
        String v = s.replace("\r", " ").replace("\n", " ");
        if (v.contains(",") || v.contains("\"")) {
            return "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }
}
