package org.yeyushengfaning.campuseventandeticketingplatform.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.config.AppProperties;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.OperationResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.PayResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RefundResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegisterRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegisterResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegistrationView;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Event;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.EventSession;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.OrderEntity;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.PaymentRecord;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Refund;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Registration;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Ticket;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.TicketType;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Venue;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventSessionMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.OrderMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.PaymentRecordMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.RefundMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.RegistrationMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.TicketMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.TicketTypeMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.VenueMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.util.NoGenerator;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 报名 / 名额 / 订单支付 / 取消 / 退票 的核心业务。
 *
 * <p>名额扣减链路：用户级 Redis 锁 → 幂等键检查 → 规则校验（重复报名、时间冲突、限购、截止时间）
 * → Redis Lua 预扣 → 数据库事务内条件更新扣减名额 → 写报名 + 出票/建订单 → 提交后回写 Redis 余票缓存。
 * 任一环节失败都会释放预扣并回写缓存；数据库条件更新与唯一约束是防超卖的最终保证。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RegistrationService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final RegistrationMapper registrationMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final EventSessionMapper sessionMapper;
    private final EventMapper eventMapper;
    private final VenueMapper venueMapper;
    private final TicketMapper ticketMapper;
    private final OrderMapper orderMapper;
    private final PaymentRecordMapper paymentRecordMapper;
    private final RefundMapper refundMapper;
    private final RedisQuotaSupport redisQuota;
    private final QrCodeService qrCodeService;
    private final NotificationService notificationService;
    private final WaitlistService waitlistService;
    private final AppProperties appProperties;
    private final TransactionTemplate transactionTemplate;

    // ------------------------------------------------------------------ 报名

    public RegisterResult register(Long userId, RegisterRequest req) {
        String idemKey = normalize(req.idempotencyKey());
        if (idemKey != null) {
            Registration existing = findByIdempotencyKey(idemKey);
            if (existing != null) {
                if (!existing.getUserId().equals(userId)) {
                    throw new BizException(ErrorCode.CONFLICT, "幂等键冲突，请更换后重试");
                }
                return buildExistingResult(existing, "重复提交，返回已有报名结果");
            }
        }
        RedisQuotaSupport.LockHandle lock = redisQuota.lockUser(userId, 8000);
        try {
            if (idemKey != null) {
                Registration existing = findByIdempotencyKey(idemKey);
                if (existing != null) {
                    if (!existing.getUserId().equals(userId)) {
                        throw new BizException(ErrorCode.CONFLICT, "幂等键冲突，请更换后重试");
                    }
                    return buildExistingResult(existing, "重复提交，返回已有报名结果");
                }
            }
            RegContext ctx = loadAndValidateForRegister(req.sessionId(), req.ticketTypeId());
            checkDuplicate(userId, ctx.session());
            checkTimeConflict(userId, ctx.session());
            checkLimit(userId, ctx.ticketType());

            boolean reserved = false;
            if (redisQuota.tryReserve(ctx.ticketType().getId())) {
                reserved = true;
            } else {
                // 缓存判定无余票时，以数据库为准再确认一次，避免缓存过期导致误拒
                TicketType fresh = ticketTypeMapper.selectById(ctx.ticketType().getId());
                if (fresh == null || fresh.getRemainingQuota() <= 0) {
                    throw new BizException(ErrorCode.SOLD_OUT);
                }
                redisQuota.syncQuota(fresh.getId(), fresh.getRemainingQuota());
                if (redisQuota.tryReserve(fresh.getId())) {
                    reserved = true;
                } else {
                    throw new BizException(ErrorCode.SOLD_OUT);
                }
            }

            RegisterResult result;
            try {
                result = transactionTemplate.execute(status -> doRegisterTx(userId, ctx, idemKey));
            } catch (RuntimeException e) {
                if (reserved) {
                    redisQuota.releaseReserve(ctx.ticketType().getId());
                }
                syncQuotaFromDb(ctx.ticketType().getId());
                if (e instanceof DuplicateKeyException) {
                    if (idemKey != null) {
                        Registration existing = findByIdempotencyKey(idemKey);
                        if (existing != null && existing.getUserId().equals(userId)) {
                            return buildExistingResult(existing, "重复提交，返回已有报名结果");
                        }
                    }
                    throw new BizException(ErrorCode.DUPLICATE_REGISTRATION);
                }
                throw e;
            }
            syncQuotaFromDb(ctx.ticketType().getId());
            return result;
        } finally {
            redisQuota.unlock(lock);
        }
    }

    private RegisterResult doRegisterTx(Long userId, RegContext ctx, String idemKey) {
        int deducted = ticketTypeMapper.deductQuota(ctx.ticketType().getId());
        if (deducted == 0) {
            throw new BizException(ErrorCode.SOLD_OUT);
        }
        LocalDateTime now = LocalDateTime.now();
        boolean free = Enums.TicketKind.FREE.name().equals(ctx.ticketType().getKind());
        Registration reg = new Registration();
        reg.setRegistrationNo(NoGenerator.registrationNo());
        reg.setUserId(userId);
        reg.setEventId(ctx.event().getId());
        reg.setSessionId(ctx.session().getId());
        reg.setTicketTypeId(ctx.ticketType().getId());
        reg.setStatus(free ? Enums.RegistrationStatus.CONFIRMED.name() : Enums.RegistrationStatus.PENDING_PAYMENT.name());
        reg.setIdempotencyKey(idemKey);
        reg.setCreatedAt(now);
        reg.setUpdatedAt(now);
        registrationMapper.insert(reg);

        if (free) {
            Ticket ticket = createTicket(reg, now);
            waitlistService.fulfillOnRegister(userId, ctx.session().getId(), ctx.ticketType().getId(), reg.getId(), now);
            notificationService.send(userId, Enums.NotificationType.REGISTRATION_SUCCESS, "报名成功",
                    "你已成功报名「" + ctx.event().getTitle() + "」（" + ctx.session().getStartTime().format(TIME_FMT)
                            + "）的「" + ctx.ticketType().getName() + "」，电子票号 " + ticket.getTicketNo()
                            + "，请按时到场并凭电子票二维码入场。", reg.getId());
            String qrContent = qrCodeService.qrContent(ticket.getTicketNo());
            return new RegisterResult(reg.getId(), reg.getRegistrationNo(), reg.getStatus(), ticket.getTicketNo(),
                    null, null, BigDecimal.ZERO, null, qrContent, qrCodeService.qrImageDataUrl(qrContent),
                    "报名成功，已生成电子票");
        }

        int expireMinutes = appProperties.getRegistration().getOrderExpireMinutes();
        OrderEntity order = new OrderEntity();
        order.setOrderNo(NoGenerator.orderNo());
        order.setUserId(userId);
        order.setRegistrationId(reg.getId());
        order.setTicketTypeId(ctx.ticketType().getId());
        order.setAmount(ctx.ticketType().getPrice());
        order.setStatus(Enums.OrderStatus.PENDING_PAYMENT.name());
        order.setExpireAt(now.plusMinutes(expireMinutes));
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        orderMapper.insert(order);
        registrationMapper.linkOrder(reg.getId(), order.getId());
        return new RegisterResult(reg.getId(), reg.getRegistrationNo(), reg.getStatus(), null,
                order.getOrderNo(), order.getStatus(), order.getAmount(), order.getExpireAt(), null, null,
                "下单成功，请在 " + order.getExpireAt().format(TIME_FMT) + " 前完成支付");
    }

    private RegContext loadAndValidateForRegister(Long sessionId, Long ticketTypeId) {
        EventSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        TicketType ticketType = ticketTypeMapper.selectById(ticketTypeId);
        if (ticketType == null || !ticketType.getSessionId().equals(session.getId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "票种不存在或不属于该场次");
        }
        Event event = eventMapper.selectById(session.getEventId());
        if (event == null || !Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.EVENT_NOT_AVAILABLE);
        }
        LocalDateTime now = LocalDateTime.now();
        if (!"ACTIVE".equals(session.getStatus()) || !now.isBefore(session.getRegistrationDeadline())
                || !now.isBefore(session.getStartTime())) {
            throw new BizException(ErrorCode.DEADLINE_PASSED);
        }
        if (!"ACTIVE".equals(ticketType.getStatus())) {
            throw new BizException(ErrorCode.EVENT_NOT_AVAILABLE, "票种已停用");
        }
        return new RegContext(event, session, ticketType);
    }

    private void checkDuplicate(Long userId, EventSession session) {
        long count = registrationMapper.selectCount(new LambdaQueryWrapper<Registration>()
                .eq(Registration::getUserId, userId)
                .eq(Registration::getSessionId, session.getId())
                .in(Registration::getStatus, Enums.RegistrationStatus.CONFIRMED.name(),
                        Enums.RegistrationStatus.PENDING_PAYMENT.name()));
        if (count > 0) {
            throw new BizException(ErrorCode.DUPLICATE_REGISTRATION);
        }
    }

    private void checkTimeConflict(Long userId, EventSession session) {
        List<Registration> conflicts = registrationMapper.selectTimeConflicts(
                userId, session.getStartTime(), session.getEndTime(), session.getId());
        if (!conflicts.isEmpty()) {
            Registration c = conflicts.get(0);
            Event ce = eventMapper.selectById(c.getEventId());
            EventSession cs = sessionMapper.selectById(c.getSessionId());
            String title = ce != null ? ce.getTitle() : "其他活动";
            String range = cs != null
                    ? cs.getStartTime().format(TIME_FMT) + " ~ " + cs.getEndTime().format(TIME_FMT) : "";
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("conflictRegistrationId", c.getId());
            data.put("conflictEventId", c.getEventId());
            data.put("conflictEventTitle", title);
            data.put("conflictSessionId", c.getSessionId());
            data.put("conflictTimeRange", range);
            throw new BizException(ErrorCode.TIME_CONFLICT,
                    "与已报名场次时间冲突：「" + title + "」" + range + "，请先调整计划", data);
        }
    }

    private void checkLimit(Long userId, TicketType ticketType) {
        long used = registrationMapper.countUserTicketType(userId, ticketType.getId());
        if (used >= ticketType.getMaxPerUser()) {
            throw new BizException(ErrorCode.LIMIT_EXCEEDED,
                    "该票种每人限购 " + ticketType.getMaxPerUser() + " 张，你已购买或报名 " + used + " 张");
        }
    }

    // ------------------------------------------------------------------ 支付

    public PayResult pay(Long userId, String orderNo, String idempotencyKey) {
        String key = normalize(idempotencyKey);
        OrderEntity order = orderMapper.selectOne(new LambdaQueryWrapper<OrderEntity>().eq(OrderEntity::getOrderNo, orderNo));
        if (order == null || !order.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        if (key != null) {
            PayResult idem = tryExistingPayment(order, key);
            if (idem != null) {
                return idem;
            }
        }
        if (Enums.OrderStatus.PAID.name().equals(order.getStatus())) {
            throw new BizException(ErrorCode.ALREADY_PAID);
        }
        if (Enums.OrderStatus.CANCELLED.name().equals(order.getStatus())) {
            throw new BizException(ErrorCode.ORDER_EXPIRED, "订单已取消，请重新报名");
        }
        if (Enums.OrderStatus.REFUNDED.name().equals(order.getStatus())) {
            throw new BizException(ErrorCode.ORDER_EXPIRED, "订单已退款，无法支付");
        }
        if (LocalDateTime.now().isAfter(order.getExpireAt())) {
            expireOrder(order.getId());
            throw new BizException(ErrorCode.ORDER_EXPIRED);
        }
        try {
            AtomicBoolean expired = new AtomicBoolean(false);
            PayResult result = transactionTemplate.execute(status -> doPayTx(order.getId(), key, expired));
            if (expired.get()) {
                syncQuotaFromDb(order.getTicketTypeId());
                throw new BizException(ErrorCode.ORDER_EXPIRED);
            }
            return result;
        } catch (DuplicateKeyException e) {
            if (key != null) {
                PayResult idem = tryExistingPayment(orderMapper.selectById(order.getId()), key);
                if (idem != null) {
                    return idem;
                }
            }
            throw e;
        }
    }

    private PayResult tryExistingPayment(OrderEntity order, String key) {
        PaymentRecord existing = paymentRecordMapper.selectOne(
                new LambdaQueryWrapper<PaymentRecord>().eq(PaymentRecord::getIdempotencyKey, key));
        if (existing == null) {
            return null;
        }
        if (!existing.getOrderId().equals(order.getId())) {
            throw new BizException(ErrorCode.CONFLICT, "幂等键冲突，请更换后重试");
        }
        Ticket ticket = findTicketByRegistration(order.getRegistrationId());
        String qrContent = null;
        String qrImage = null;
        if (ticket != null && Enums.TicketStatus.VALID.name().equals(ticket.getStatus())) {
            qrContent = qrCodeService.qrContent(ticket.getTicketNo());
            qrImage = qrCodeService.qrImageDataUrl(qrContent);
        }
        return new PayResult(order.getOrderNo(), order.getStatus(), existing.getPaymentNo(),
                ticket != null ? ticket.getTicketNo() : null, qrContent, qrImage,
                "重复支付请求，返回原支付结果");
    }

    private PayResult doPayTx(Long orderId, String key, AtomicBoolean expiredFlag) {
        OrderEntity order = orderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        if (Enums.OrderStatus.PAID.name().equals(order.getStatus())) {
            throw new BizException(ErrorCode.ALREADY_PAID);
        }
        if (!Enums.OrderStatus.PENDING_PAYMENT.name().equals(order.getStatus())) {
            throw new BizException(ErrorCode.ORDER_EXPIRED, "订单已取消或过期，请重新报名");
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isAfter(order.getExpireAt())) {
            cancelExpiredOrderInTx(order, now);
            expiredFlag.set(true);
            return null;
        }
        if (orderMapper.markPaid(orderId, now) == 0) {
            throw new BizException(ErrorCode.ALREADY_PAID);
        }
        PaymentRecord payment = new PaymentRecord();
        payment.setPaymentNo(NoGenerator.paymentNo());
        payment.setOrderId(orderId);
        payment.setIdempotencyKey(key != null ? key : "AUTO-" + payment.getPaymentNo());
        payment.setAmount(order.getAmount());
        payment.setStatus("SUCCESS");
        payment.setPaidAt(now);
        payment.setCreatedAt(now);
        paymentRecordMapper.insert(payment);

        if (registrationMapper.confirmPending(order.getRegistrationId()) == 0) {
            throw new BizException(ErrorCode.CONFLICT, "报名状态已变化，无法完成支付");
        }
        Registration reg = registrationMapper.selectById(order.getRegistrationId());
        Ticket ticket = createTicket(reg, now);
        waitlistService.fulfillOnRegister(reg.getUserId(), reg.getSessionId(), reg.getTicketTypeId(), reg.getId(), now);
        Event event = eventMapper.selectById(reg.getEventId());
        TicketType ticketType = ticketTypeMapper.selectById(reg.getTicketTypeId());
        EventSession session = sessionMapper.selectById(reg.getSessionId());
        notificationService.send(reg.getUserId(), Enums.NotificationType.PAYMENT_SUCCESS, "支付成功",
                "你已成功支付「" + (event != null ? event.getTitle() : "活动") + "」（"
                        + (session != null ? session.getStartTime().format(TIME_FMT) : "") + "）「"
                        + (ticketType != null ? ticketType.getName() : "票种") + "」票款 ¥"
                        + order.getAmount().toPlainString() + "，电子票号 " + ticket.getTicketNo() + "，请凭二维码入场。",
                reg.getId());
        String qrContent = qrCodeService.qrContent(ticket.getTicketNo());
        return new PayResult(order.getOrderNo(), Enums.OrderStatus.PAID.name(), payment.getPaymentNo(),
                ticket.getTicketNo(), qrContent, qrCodeService.qrImageDataUrl(qrContent), "支付成功，电子票已生成");
    }

    // ------------------------------------------------------------------ 取消 / 退票

    public OperationResult cancel(Long userId, Long registrationId) {
        AtomicReference<Long> ticketTypeRef = new AtomicReference<>();
        transactionTemplate.executeWithoutResult(status -> {
            Registration reg = registrationMapper.selectByIdForUpdate(registrationId);
            if (reg == null || !reg.getUserId().equals(userId)) {
                throw new BizException(ErrorCode.NOT_FOUND, "报名记录不存在");
            }
            if (!Enums.RegistrationStatus.CONFIRMED.name().equals(reg.getStatus())
                    && !Enums.RegistrationStatus.PENDING_PAYMENT.name().equals(reg.getStatus())) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE, "当前报名状态不可取消");
            }
            EventSession session = sessionMapper.selectById(reg.getSessionId());
            LocalDateTime now = LocalDateTime.now();
            if (session == null || !now.isBefore(session.getStartTime())) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE, "活动已开场，不可取消报名");
            }
            Ticket ticket = findTicketByRegistration(reg.getId());
            if (ticket != null && (Enums.TicketStatus.USED.name().equals(ticket.getStatus()) || ticket.getCheckedInAt() != null)) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE, "电子票已核验，不可取消报名");
            }
            OrderEntity order = findOrderByRegistration(reg.getId());
            if (order != null && Enums.OrderStatus.PAID.name().equals(order.getStatus())) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE, "付费票已支付，请申请退票");
            }
            if (registrationMapper.cancelIfActive(reg.getId(), now) == 0) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE);
            }
            if (ticket != null && ticketMapper.voidByRegistration(reg.getId()) == 0) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE, "电子票状态已变化，取消失败");
            }
            if (order != null) {
                orderMapper.cancelPending(order.getId());
            }
            ticketTypeMapper.restoreQuota(reg.getTicketTypeId());
            ticketTypeRef.set(reg.getTicketTypeId());
            Event event = eventMapper.selectById(reg.getEventId());
            notificationService.send(userId, Enums.NotificationType.REGISTRATION_CANCELLED, "报名已取消",
                    "你已取消「" + (event != null ? event.getTitle() : "活动") + "」的报名，名额已释放给其他同学。", reg.getId());
            waitlistService.notifyNext(reg.getTicketTypeId());
        });
        syncQuotaFromDb(ticketTypeRef.get());
        return new OperationResult("CANCELLED", "报名已取消，名额已释放");
    }

    public RefundResult refund(Long userId, Long registrationId, String reason) {
        AtomicReference<Long> ticketTypeRef = new AtomicReference<>();
        AtomicReference<Refund> refundRef = new AtomicReference<>();
        AtomicReference<String> orderNoRef = new AtomicReference<>();
        transactionTemplate.executeWithoutResult(status -> {
            Registration reg = registrationMapper.selectByIdForUpdate(registrationId);
            if (reg == null || !reg.getUserId().equals(userId)) {
                throw new BizException(ErrorCode.NOT_FOUND, "报名记录不存在");
            }
            if (Enums.RegistrationStatus.REFUNDED.name().equals(reg.getStatus())) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE, "该报名已退票，请勿重复申请");
            }
            if (!Enums.RegistrationStatus.CONFIRMED.name().equals(reg.getStatus())) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE);
            }
            TicketType ticketType = ticketTypeMapper.selectById(reg.getTicketTypeId());
            if (ticketType == null || !Enums.TicketKind.PAID.name().equals(ticketType.getKind())) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE, "免费票无需退票，可直接取消报名");
            }
            EventSession session = sessionMapper.selectById(reg.getSessionId());
            LocalDateTime now = LocalDateTime.now();
            if (session == null || !now.isBefore(session.getStartTime())) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE, "活动已开场，不可退票");
            }
            Ticket ticket = findTicketByRegistration(reg.getId());
            if (ticket != null && (!Enums.TicketStatus.VALID.name().equals(ticket.getStatus()) || ticket.getCheckedInAt() != null)) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE, "电子票已核验或已失效，不可退票");
            }
            OrderEntity order = findOrderByRegistration(reg.getId());
            if (order == null || !Enums.OrderStatus.PAID.name().equals(order.getStatus())) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE, "订单未支付或已退款，不可退票");
            }
            if (registrationMapper.refundIfConfirmed(reg.getId(), now) == 0) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE);
            }
            if (ticket != null && ticketMapper.voidByRegistration(reg.getId()) == 0) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE, "电子票状态已变化，退票失败");
            }
            if (orderMapper.markRefunded(order.getId()) == 0) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE);
            }
            Refund refund = new Refund();
            refund.setRefundNo(NoGenerator.refundNo());
            refund.setOrderId(order.getId());
            refund.setRegistrationId(reg.getId());
            refund.setUserId(userId);
            refund.setAmount(order.getAmount());
            refund.setReason(reason == null || reason.isBlank() ? "用户申请退票" : reason.strip());
            refund.setStatus("SUCCESS");
            refund.setProcessedAt(now);
            refund.setCreatedAt(now);
            refundMapper.insert(refund);
            refundRef.set(refund);
            orderNoRef.set(order.getOrderNo());
            ticketTypeMapper.restoreQuota(reg.getTicketTypeId());
            ticketTypeRef.set(reg.getTicketTypeId());
            Event event = eventMapper.selectById(reg.getEventId());
            notificationService.send(userId, Enums.NotificationType.REFUND_SUCCESS, "退票成功",
                    "你已退掉「" + (event != null ? event.getTitle() : "活动") + "」的「" + ticketType.getName()
                            + "」，退款 ¥" + order.getAmount().toPlainString() + " 已模拟原路退回，名额已释放。", reg.getId());
            waitlistService.notifyNext(reg.getTicketTypeId());
        });
        syncQuotaFromDb(ticketTypeRef.get());
        Refund refund = refundRef.get();
        return new RefundResult(refund.getRefundNo(), orderNoRef.get(), refund.getAmount(),
                Enums.RegistrationStatus.REFUNDED.name(), "退票成功，退款已模拟原路退回");
    }

    // ------------------------------------------------------------------ 订单超时

    /**
     * 取消超时未支付订单并释放名额。返回是否实际执行了取消。
     */
    public boolean expireOrder(Long orderId) {
        AtomicReference<Long> ticketTypeRef = new AtomicReference<>();
        Boolean done = transactionTemplate.execute(status -> {
            OrderEntity order = orderMapper.selectByIdForUpdate(orderId);
            if (order == null || !Enums.OrderStatus.PENDING_PAYMENT.name().equals(order.getStatus())) {
                return false;
            }
            if (LocalDateTime.now().isBefore(order.getExpireAt())) {
                return false;
            }
            boolean cancelled = cancelExpiredOrderInTx(order, LocalDateTime.now());
            ticketTypeRef.set(order.getTicketTypeId());
            return cancelled;
        });
        if (Boolean.TRUE.equals(done)) {
            syncQuotaFromDb(ticketTypeRef.get());
            return true;
        }
        return false;
    }

    /**
     * 必须在事务内、且已持有订单行锁时调用。
     */
    private boolean cancelExpiredOrderInTx(OrderEntity order, LocalDateTime now) {
        if (orderMapper.cancelPending(order.getId()) == 0) {
            return false;
        }
        int expired = registrationMapper.expirePending(order.getRegistrationId());
        if (expired == 0) {
            return false;
        }
        ticketTypeMapper.restoreQuota(order.getTicketTypeId());
        Registration reg = registrationMapper.selectById(order.getRegistrationId());
        Event event = reg != null ? eventMapper.selectById(reg.getEventId()) : null;
        notificationService.send(order.getUserId(), Enums.NotificationType.REGISTRATION_CANCELLED, "订单超时取消",
                "你在「" + (event != null ? event.getTitle() : "活动") + "」的订单因超时未支付已自动取消，名额已释放。", order.getRegistrationId());
        waitlistService.notifyNext(order.getTicketTypeId());
        return true;
    }

    /**
     * 报名前置校验（供 AI 智能体生成待确认操作前使用），规则与真实报名一致，但不扣减名额。
     */
    public RegistrationPrecheck precheck(Long userId, Long sessionId, Long ticketTypeId) {
        RegContext ctx = loadAndValidateForRegister(sessionId, ticketTypeId);
        checkDuplicate(userId, ctx.session());
        checkTimeConflict(userId, ctx.session());
        checkLimit(userId, ctx.ticketType());
        TicketType fresh = ticketTypeMapper.selectById(ticketTypeId);
        Venue venue = ctx.session().getVenueId() != null ? venueMapper.selectById(ctx.session().getVenueId()) : null;
        int remaining = fresh != null && fresh.getRemainingQuota() != null ? fresh.getRemainingQuota() : 0;
        return new RegistrationPrecheck(ctx.event().getId(), ctx.session().getId(), ticketTypeId,
                ctx.event().getTitle(), venue != null ? venue.getName() : null,
                ctx.session().getStartTime(), ctx.session().getEndTime(),
                ctx.ticketType().getName(), ctx.ticketType().getKind(), ctx.ticketType().getPrice(),
                remaining, ctx.ticketType().getTotalQuota(), ctx.ticketType().getMaxPerUser(), remaining <= 0);
    }

    /**
     * 重新构造某条已有报名的结果（用于幂等重放，例如 AI 待确认操作的重复确认）。
     */
    public RegisterResult resultForRegistration(Long registrationId, String message) {
        Registration reg = registrationMapper.selectById(registrationId);
        if (reg == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "报名记录不存在");
        }
        return buildExistingResult(reg, message);
    }

    /**
     * 报名前置校验结果。
     */
    public record RegistrationPrecheck(
            Long eventId,
            Long sessionId,
            Long ticketTypeId,
            String eventTitle,
            String venueName,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String ticketTypeName,
            String kind,
            BigDecimal price,
            int remainingQuota,
            int totalQuota,
            int maxPerUser,
            boolean soldOut) {
    }

    // ------------------------------------------------------------------ 查询

    public PageResult<RegistrationView> listMyRegistrations(Long userId, String status, int page, int size) {
        LambdaQueryWrapper<Registration> qw = new LambdaQueryWrapper<Registration>()
                .eq(Registration::getUserId, userId)
                .eq(status != null && !status.isBlank(), Registration::getStatus, status)
                .orderByDesc(Registration::getCreatedAt)
                .orderByDesc(Registration::getId);
        Page<Registration> p = registrationMapper.selectPage(new Page<>(page, size), qw);
        List<RegistrationView> views = p.getRecords().stream().map(this::toRegistrationView).toList();
        return new PageResult<>(views, p.getTotal(), p.getCurrent(), p.getSize());
    }

    public RegistrationView getMyRegistration(Long userId, Long registrationId) {
        Registration reg = registrationMapper.selectById(registrationId);
        if (reg == null || !reg.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "报名记录不存在");
        }
        return toRegistrationView(reg);
    }

    public RegistrationView toRegistrationView(Registration reg) {
        Event event = eventMapper.selectById(reg.getEventId());
        EventSession session = sessionMapper.selectById(reg.getSessionId());
        TicketType ticketType = ticketTypeMapper.selectById(reg.getTicketTypeId());
        Venue venue = session != null && session.getVenueId() != null ? venueMapper.selectById(session.getVenueId()) : null;
        Ticket ticket = findTicketByRegistration(reg.getId());
        OrderEntity order = findOrderByRegistration(reg.getId());
        LocalDateTime now = LocalDateTime.now();

        boolean beforeStart = session != null && now.isBefore(session.getStartTime());
        boolean ticketValid = ticket != null && Enums.TicketStatus.VALID.name().equals(ticket.getStatus())
                && ticket.getCheckedInAt() == null;
        boolean paid = order != null && Enums.OrderStatus.PAID.name().equals(order.getStatus());
        boolean unpaidPending = Enums.RegistrationStatus.PENDING_PAYMENT.name().equals(reg.getStatus())
                && (order == null || Enums.OrderStatus.PENDING_PAYMENT.name().equals(order.getStatus()));
        boolean cancellable = beforeStart && ((unpaidPending)
                || (Enums.RegistrationStatus.CONFIRMED.name().equals(reg.getStatus()) && ticketValid && !paid));
        boolean refundable = beforeStart && ticketValid && paid
                && Enums.RegistrationStatus.CONFIRMED.name().equals(reg.getStatus())
                && ticketType != null && Enums.TicketKind.PAID.name().equals(ticketType.getKind());

        String qrContent = null;
        String qrImage = null;
        if (ticket != null && Enums.TicketStatus.VALID.name().equals(ticket.getStatus())) {
            qrContent = qrCodeService.qrContent(ticket.getTicketNo());
            qrImage = qrCodeService.qrImageDataUrl(qrContent);
        }
        return new RegistrationView(
                reg.getId(), reg.getRegistrationNo(), reg.getEventId(),
                event != null ? event.getTitle() : null,
                event != null ? event.getCategory() : null,
                event != null ? event.getCoverUrl() : null,
                reg.getSessionId(),
                venue != null ? venue.getName() : null,
                venue != null ? venue.getLocation() : null,
                session != null ? session.getStartTime() : null,
                session != null ? session.getEndTime() : null,
                reg.getTicketTypeId(), ticketType != null ? ticketType.getName() : null,
                ticketType != null ? ticketType.getKind() : null,
                ticketType != null ? ticketType.getPrice() : null,
                reg.getStatus(),
                order != null ? order.getOrderNo() : null,
                order != null ? order.getStatus() : null,
                order != null ? order.getAmount() : null,
                order != null ? order.getExpireAt() : null,
                ticket != null ? ticket.getId() : null,
                ticket != null ? ticket.getTicketNo() : null,
                ticket != null ? ticket.getStatus() : null,
                ticket != null ? ticket.getCheckedInAt() : null,
                qrContent, qrImage,
                Enums.RegistrationStatus.WAITLISTED.name().equals(reg.getStatus())
                        ? waitlistService.findEntryIdByRegistration(reg.getId()) : null,
                cancellable, refundable, reg.getCreatedAt());
    }

    // ------------------------------------------------------------------ 内部工具

    private Ticket createTicket(Registration reg, LocalDateTime now) {
        Ticket ticket = new Ticket();
        ticket.setTicketNo(NoGenerator.ticketNo());
        ticket.setRegistrationId(reg.getId());
        ticket.setEventId(reg.getEventId());
        ticket.setSessionId(reg.getSessionId());
        ticket.setUserId(reg.getUserId());
        ticket.setTicketTypeId(reg.getTicketTypeId());
        ticket.setStatus(Enums.TicketStatus.VALID.name());
        ticket.setCreatedAt(now);
        ticket.setUpdatedAt(now);
        ticketMapper.insert(ticket);
        return ticket;
    }

    private RegisterResult buildExistingResult(Registration reg, String message) {
        Ticket ticket = findTicketByRegistration(reg.getId());
        OrderEntity order = findOrderByRegistration(reg.getId());
        String qrContent = null;
        String qrImage = null;
        if (ticket != null && Enums.TicketStatus.VALID.name().equals(ticket.getStatus())) {
            qrContent = qrCodeService.qrContent(ticket.getTicketNo());
            qrImage = qrCodeService.qrImageDataUrl(qrContent);
        }
        return new RegisterResult(reg.getId(), reg.getRegistrationNo(), reg.getStatus(),
                ticket != null ? ticket.getTicketNo() : null,
                order != null ? order.getOrderNo() : null,
                order != null ? order.getStatus() : null,
                order != null ? order.getAmount() : null,
                order != null ? order.getExpireAt() : null,
                qrContent, qrImage, message);
    }

    private Registration findByIdempotencyKey(String key) {
        return registrationMapper.selectOne(new LambdaQueryWrapper<Registration>()
                .eq(Registration::getIdempotencyKey, key));
    }

    private Ticket findTicketByRegistration(Long registrationId) {
        return ticketMapper.selectOne(new LambdaQueryWrapper<Ticket>().eq(Ticket::getRegistrationId, registrationId));
    }

    private OrderEntity findOrderByRegistration(Long registrationId) {
        return orderMapper.selectOne(new LambdaQueryWrapper<OrderEntity>().eq(OrderEntity::getRegistrationId, registrationId));
    }

    private void syncQuotaFromDb(Long ticketTypeId) {
        if (ticketTypeId == null) {
            return;
        }
        TicketType fresh = ticketTypeMapper.selectById(ticketTypeId);
        if (fresh != null) {
            redisQuota.syncQuota(ticketTypeId, fresh.getRemainingQuota());
        }
    }

    private static String normalize(String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip();
        return t.isEmpty() ? null : t;
    }

    private record RegContext(Event event, EventSession session, TicketType ticketType) {
    }
}
