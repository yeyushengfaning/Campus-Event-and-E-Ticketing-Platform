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
 * → Redis Lua 预扣 → 数据库事务内条件更新扣减名额 → 写报名 + 出票/建订单 → 提交后以数据库真值回写 Redis 余票缓存。
 * 任一环节失败都会删除缓存键（不做增量回滚），由后续请求以数据库真值重建；
 * 数据库条件更新与唯一约束是防超卖的最终保证。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RegistrationService {

    /** 通知文案中统一使用的时间格式。 */
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** 报名记录 Mapper。 */
    private final RegistrationMapper registrationMapper;
    /** 票种 Mapper（名额条件扣减 / 回补）。 */
    private final TicketTypeMapper ticketTypeMapper;
    /** 场次 Mapper。 */
    private final EventSessionMapper sessionMapper;
    /** 活动 Mapper（校验活动已发布、拼通知文案）。 */
    private final EventMapper eventMapper;
    /** 场地 Mapper（仅用于报名前置校验返回场地名）。 */
    private final VenueMapper venueMapper;
    /** 电子票 Mapper。 */
    private final TicketMapper ticketMapper;
    /** 订单 Mapper。 */
    private final OrderMapper orderMapper;
    /** 支付流水 Mapper（支付幂等键唯一约束）。 */
    private final PaymentRecordMapper paymentRecordMapper;
    /** 退款记录 Mapper。 */
    private final RefundMapper refundMapper;
    /** Redis 余票缓存与用户级锁支持（Lua 预扣、回写、删键、分布式锁）。 */
    private final RedisQuotaSupport redisQuota;
    /** 二维码内容签名与图片生成。 */
    private final QrCodeService qrCodeService;
    /** 站内通知发送。 */
    private final NotificationService notificationService;
    /** 候补队列：释放名额后通知下一位、报名成功后标记候补已满足。 */
    private final WaitlistService waitlistService;
    /** 应用配置（订单支付超时分钟数等）。 */
    private final AppProperties appProperties;
    /** 编程式事务模板：把「扣名额 + 写报名 + 出票/建订单」收进同一个数据库事务。 */
    private final TransactionTemplate transactionTemplate;

    // ------------------------------------------------------------------ 报名

    /**
     * 用户报名某场次的某个票种。
     *
     * <p>流程：幂等键预查（无锁快路径，重复提交直接返回原结果）→ 获取用户级 Redis 锁 →
     * 锁内再次检查幂等键 → 规则校验（场次/票种有效、重复报名、时间冲突、限购）→
     * Redis Lua 预扣名额（缓存判定无票时回查数据库再确认，避免过期缓存误拒）→
     * 数据库事务内条件扣减名额并写报名（免费票出票 + 通知；付费票生成待支付订单）→
     * 提交后以数据库真值回写 Redis 余票缓存。任何失败都会删除余票缓存键并释放用户锁。</p>
     *
     * @param userId 报名用户 ID（来自登录态，不信任请求体）
     * @param req    报名请求（场次 ID、票种 ID、可选幂等键）
     * @return 报名结果：免费票含票号与二维码；付费票含订单号、金额与支付截止时间
     * @throws BizException 场次/票种不存在（NOT_FOUND）、活动不可报名或票种停用（EVENT_NOT_AVAILABLE）、
     *                      截止或已开场（DEADLINE_PASSED）、重复报名（DUPLICATE_REGISTRATION）、
     *                      时间冲突（TIME_CONFLICT）、超出限购（LIMIT_EXCEEDED）、
     *                      无余票（SOLD_OUT）、幂等键被他人占用（CONFLICT）
     */
    public RegisterResult register(Long userId, RegisterRequest req) {
        try {
            RegisterResult result = registerInternal(userId, req);
            // 事务已提交（或幂等命中已返回）后再记录成功，避免事务回滚却误报成功
            log.info("报名成功 userId={} sessionId={} ticketTypeId={} registrationId={} status={} orderNo={} msg={}",
                    userId, req.sessionId(), req.ticketTypeId(), result.registrationId(), result.status(), result.orderNo(), result.message());
            return result;
        } catch (BizException e) {
            log.warn("报名失败 userId={} sessionId={} ticketTypeId={} code={} msg={}",
                    userId, req.sessionId(), req.ticketTypeId(), e.getErrorCode(), e.getMessage());
            throw e;
        }
    }

    /**
     * 报名核心流程：幂等键检查、用户级 Redis 锁、规则校验、名额预扣与数据库事务。
     */
    private RegisterResult registerInternal(Long userId, RegisterRequest req) {
        // 幂等键标准化：空白视为未传
        String idemKey = normalize(req.idempotencyKey());
        // 无锁快路径：同一幂等键的重复提交直接返回已有报名，不再抢锁
        if (idemKey != null) {
            Registration existing = findByIdempotencyKey(idemKey);
            if (existing != null) {
                if (!existing.getUserId().equals(userId)) {
                    throw new BizException(ErrorCode.CONFLICT, "幂等键冲突，请更换后重试");
                }
                return buildExistingResult(existing, "重复提交，返回已有报名结果");
            }
        }
        // 同一用户的并发报名串行化，避免同一用户多请求穿透限购/重复校验
        RedisQuotaSupport.LockHandle lock = redisQuota.lockUser(userId, 8000);
        try {
            // 锁内二次检查幂等键：并发重复请求可能已在等锁期间完成报名
            if (idemKey != null) {
                Registration existing = findByIdempotencyKey(idemKey);
                if (existing != null) {
                    if (!existing.getUserId().equals(userId)) {
                        throw new BizException(ErrorCode.CONFLICT, "幂等键冲突，请更换后重试");
                    }
                    return buildExistingResult(existing, "重复提交，返回已有报名结果");
                }
            }
            // 校验活动已发布、场次/票种有效、未过报名截止时间且未开场
            RegContext ctx = loadAndValidateForRegister(req.sessionId(), req.ticketTypeId());
            checkDuplicate(userId, ctx.session());
            checkTimeConflict(userId, ctx.session());
            checkLimit(userId, ctx.ticketType());

            if (!redisQuota.tryReserve(ctx.ticketType().getId())) {
                // 缓存判定无余票时，以数据库为准再确认一次，避免缓存过期导致误拒
                TicketType fresh = ticketTypeMapper.selectById(ctx.ticketType().getId());
                if (fresh == null || fresh.getRemainingQuota() <= 0) {
                    throw new BizException(ErrorCode.SOLD_OUT);
                }
                redisQuota.syncQuota(fresh.getId(), fresh.getRemainingQuota());
                if (!redisQuota.tryReserve(fresh.getId())) {
                    throw new BizException(ErrorCode.SOLD_OUT);
                }
            }

            RegisterResult result;
            try {
                // 数据库事务：条件扣减名额 → 写报名 → 免费票出票 / 付费票建订单
                result = transactionTemplate.execute(status -> doRegisterTx(userId, ctx, idemKey));
            } catch (RuntimeException e) {
                // 缓存失败路径不做增量回滚（INCR 补偿），直接删除缓存键；下一次请求以数据库真值重建
                redisQuota.evictQuota(ctx.ticketType().getId());
                if (e instanceof DuplicateKeyException) {
                    // 幂等键唯一约束冲突：说明同一幂等键已被并发请求抢先插入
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
            // 事务提交成功后，用数据库余量真值回写 Redis 缓存（覆盖 Lua 预扣产生的偏差）
            syncQuotaFromDb(ctx.ticketType().getId());
            return result;
        } finally {
            // 释放用户级锁（Lua 比较 token 后删除，避免误删他人锁）
            redisQuota.unlock(lock);
        }
    }

    /**
     * 报名数据库事务体：必须在事务内调用。
     *
     * <p>先以条件更新扣减名额（{@code remaining_quota >= 1} 才成功，防超卖的最后防线），
     * 再写报名记录：免费票直接置为 CONFIRMED 并出票、通知；付费票置为 PENDING_PAYMENT
     * 并生成限时订单。</p>
     *
     * @param userId 报名用户 ID
     * @param ctx    已校验通过的活动/场次/票种上下文
     * @param idemKey 已标准化的幂等键（可为 null）
     * @return 报名结果
     * @throws BizException 数据库余票不足（SOLD_OUT）
     */
    private RegisterResult doRegisterTx(Long userId, RegContext ctx, String idemKey) {
        // 条件更新扣减名额：受影响行数为 0 表示余票已被抢完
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
        // 免费票报名即确认；付费票待支付
        reg.setStatus(free ? Enums.RegistrationStatus.CONFIRMED.name() : Enums.RegistrationStatus.PENDING_PAYMENT.name());
        reg.setIdempotencyKey(idemKey);
        reg.setCreatedAt(now);
        reg.setUpdatedAt(now);
        registrationMapper.insert(reg);

        if (free) {
            // 免费票：立即出票，标记候补已满足，发送报名成功通知并返回二维码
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

        // 付费票：生成待支付订单，设置支付截止时间并回链到报名记录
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

    /**
     * 加载并校验报名的场次、票种与所属活动是否可报名。
     *
     * @param sessionId    场次 ID
     * @param ticketTypeId 票种 ID
     * @return 校验通过后的活动/场次/票种上下文
     * @throws BizException 场次或票种不存在/不匹配（NOT_FOUND）、活动非已发布或票种停用（EVENT_NOT_AVAILABLE）、
     *                      场次非 ACTIVE、已过报名截止时间或已开场（DEADLINE_PASSED）
     */
    private RegContext loadAndValidateForRegister(Long sessionId, Long ticketTypeId) {
        EventSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        TicketType ticketType = ticketTypeMapper.selectById(ticketTypeId);
        // 票种必须存在且归属所报名的场次
        if (ticketType == null || !ticketType.getSessionId().equals(session.getId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "票种不存在或不属于该场次");
        }
        Event event = eventMapper.selectById(session.getEventId());
        // 只有已发布（PUBLISHED）的活动允许报名
        if (event == null || !Enums.EventStatus.PUBLISHED.name().equals(event.getStatus())) {
            throw new BizException(ErrorCode.EVENT_NOT_AVAILABLE);
        }
        LocalDateTime now = LocalDateTime.now();
        // 场次需为 ACTIVE，且当前时间早于报名截止时间与开场时间
        if (!"ACTIVE".equals(session.getStatus()) || !now.isBefore(session.getRegistrationDeadline())
                || !now.isBefore(session.getStartTime())) {
            throw new BizException(ErrorCode.DEADLINE_PASSED);
        }
        if (!"ACTIVE".equals(ticketType.getStatus())) {
            throw new BizException(ErrorCode.EVENT_NOT_AVAILABLE, "票种已停用");
        }
        return new RegContext(event, session, ticketType);
    }

    /**
     * 校验同一用户是否已在该场次存在有效报名（CONFIRMED 或 PENDING_PAYMENT）。
     *
     * @param userId  用户 ID
     * @param session 目标场次
     * @throws BizException 已存在有效报名（DUPLICATE_REGISTRATION）
     */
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

    /**
     * 校验目标场次是否与该用户已确认报名的其他场次时间冲突。
     *
     * @param userId  用户 ID
     * @param session 目标场次
     * @throws BizException 与已报名场次时间重叠（TIME_CONFLICT），data 中带冲突活动/场次/时间段信息
     */
    private void checkTimeConflict(Long userId, EventSession session) {
        List<Registration> conflicts = registrationMapper.selectTimeConflicts(
                userId, session.getStartTime(), session.getEndTime(), session.getId());
        if (!conflicts.isEmpty()) {
            // 取第一条冲突记录拼装友好提示与结构化冲突信息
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

    /**
     * 校验用户在该票种上的累计报名/购买数量是否达到每人限购上限。
     *
     * @param userId     用户 ID
     * @param ticketType 票种
     * @throws BizException 超出限购（LIMIT_EXCEEDED）
     */
    private void checkLimit(Long userId, TicketType ticketType) {
        long used = registrationMapper.countUserTicketType(userId, ticketType.getId());
        if (used >= ticketType.getMaxPerUser()) {
            throw new BizException(ErrorCode.LIMIT_EXCEEDED,
                    "该票种每人限购 " + ticketType.getMaxPerUser() + " 张，你已购买或报名 " + used + " 张");
        }
    }

    // ------------------------------------------------------------------ 支付

    /**
     * 支付待支付订单（模拟支付，成功后确认报名并出票）。
     *
     * <p>先按幂等键查找已有支付流水（重复支付请求直接返回原结果），再校验订单状态与支付截止时间；
     * 事务内行锁订单防止并发重复支付，确认报名、写支付流水、出票并发送通知。
     * 若支付时发现订单已过期，则顺带取消过期订单、释放名额并回写余票缓存。</p>
     *
     * @param userId         支付用户 ID
     * @param orderNo        订单号
     * @param idempotencyKey 可选支付幂等键
     * @return 支付结果（含电子票号与二维码）
     * @throws BizException 订单不存在（NOT_FOUND）、已支付（ALREADY_PAID）、已取消或已过期/已退款（ORDER_EXPIRED）、
     *                      报名状态已变化（CONFLICT）、幂等键冲突（CONFLICT）
     */
    public PayResult pay(Long userId, String orderNo, String idempotencyKey) {
        String key = normalize(idempotencyKey);
        OrderEntity order = orderMapper.selectOne(new LambdaQueryWrapper<OrderEntity>().eq(OrderEntity::getOrderNo, orderNo));
        if (order == null || !order.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        // 幂等键命中已有支付流水：直接返回原支付结果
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
        // 支付截止时间已过：直接置为过期取消、释放名额，并提示重新报名
        if (LocalDateTime.now().isAfter(order.getExpireAt())) {
            expireOrder(order.getId());
            throw new BizException(ErrorCode.ORDER_EXPIRED);
        }
        try {
            AtomicBoolean expired = new AtomicBoolean(false);
            // 事务内行锁订单后完成：标已支付 → 写支付流水 → 确认报名 → 出票 → 通知
            PayResult result = transactionTemplate.execute(status -> doPayTx(order.getId(), key, expired));
            if (expired.get()) {
                // 事务内发现过期并已取消订单：回写余票缓存后抛出过期异常
                syncQuotaFromDb(order.getTicketTypeId());
                throw new BizException(ErrorCode.ORDER_EXPIRED);
            }
            return result;
        } catch (DuplicateKeyException e) {
            // 支付幂等键唯一约束冲突：并发重复支付，返回先到请求的支付结果
            if (key != null) {
                PayResult idem = tryExistingPayment(orderMapper.selectById(order.getId()), key);
                if (idem != null) {
                    return idem;
                }
            }
            throw e;
        }
    }

    /**
     * 按支付幂等键查找已有支付流水并组装幂等返回结果。
     *
     * @param order 当前订单
     * @param key   支付幂等键
     * @return 已有支付结果；不存在则返回 null
     * @throws BizException 幂等键已被其他订单使用（CONFLICT）
     */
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
        // 仅 VALID 状态的电子票才返回二维码
        if (ticket != null && Enums.TicketStatus.VALID.name().equals(ticket.getStatus())) {
            qrContent = qrCodeService.qrContent(ticket.getTicketNo());
            qrImage = qrCodeService.qrImageDataUrl(qrContent);
        }
        return new PayResult(order.getOrderNo(), order.getStatus(), existing.getPaymentNo(),
                ticket != null ? ticket.getTicketNo() : null, qrContent, qrImage,
                "重复支付请求，返回原支付结果");
    }

    /**
     * 支付数据库事务体：必须在事务内调用。
     *
     * <p>对订单加行锁后复核状态与过期时间；若已过期则顺带取消订单并把 {@code expiredFlag} 置位；
     * 否则标记订单已支付、写入支付流水、确认报名、生成电子票、兑现候补并发送支付成功通知。</p>
     *
     * @param orderId     订单 ID
     * @param key         标准化的支付幂等键（可为 null，自动生成）
     * @param expiredFlag 出参：事务内发现订单过期的标记
     * @return 支付结果；订单已过期被取消时返回 null
     * @throws BizException 订单不存在（NOT_FOUND）、已支付（ALREADY_PAID）、状态非待支付（ORDER_EXPIRED）、
     *                      报名状态已变化（CONFLICT）
     */
    private PayResult doPayTx(Long orderId, String key, AtomicBoolean expiredFlag) {
        // 行锁订单，防止两个并发支付请求同时通过状态检查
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
            // 事务内发现已过期：取消订单并标记，由外层回写缓存后抛 ORDER_EXPIRED
            cancelExpiredOrderInTx(order, now);
            expiredFlag.set(true);
            return null;
        }
        // 条件更新订单为 PAID（仅 PENDING_PAYMENT 可流转）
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

        // 条件更新报名为 CONFIRMED（仅 PENDING_PAYMENT 可流转），失败说明并发下状态已变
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

    /**
     * 用户取消报名（免费票或尚未支付的付费票）。
     *
     * <p>事务内行锁报名记录后校验归属、状态、未开场、电子票未核验、订单未支付；
     * 条件更新报名为 CANCELLED、作废电子票、取消待支付订单、回补名额、发送通知并通知候补队列。
     * 事务提交后以数据库真值回写余票缓存。</p>
     *
     * @param userId         用户 ID
     * @param registrationId 报名记录 ID
     * @return 操作结果（状态 CANCELLED）
     * @throws BizException 报名不存在（NOT_FOUND）、状态不可取消/已开场/已核验/已支付需走退票（NOT_CANCELLABLE）
     */
    public OperationResult cancel(Long userId, Long registrationId) {
        AtomicReference<Long> ticketTypeRef = new AtomicReference<>();
        transactionTemplate.executeWithoutResult(status -> {
            // 行锁报名记录，避免与支付/退票/超时取消并发冲突
            Registration reg = registrationMapper.selectByIdForUpdate(registrationId);
            if (reg == null || !reg.getUserId().equals(userId)) {
                throw new BizException(ErrorCode.NOT_FOUND, "报名记录不存在");
            }
            // 只有 CONFIRMED / PENDING_PAYMENT 可取消
            if (!Enums.RegistrationStatus.CONFIRMED.name().equals(reg.getStatus())
                    && !Enums.RegistrationStatus.PENDING_PAYMENT.name().equals(reg.getStatus())) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE, "当前报名状态不可取消");
            }
            EventSession session = sessionMapper.selectById(reg.getSessionId());
            LocalDateTime now = LocalDateTime.now();
            // 已开场不可取消
            if (session == null || !now.isBefore(session.getStartTime())) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE, "活动已开场，不可取消报名");
            }
            Ticket ticket = findTicketByRegistration(reg.getId());
            // 已核验（USED 或已有核验时间）不可取消
            if (ticket != null && (Enums.TicketStatus.USED.name().equals(ticket.getStatus()) || ticket.getCheckedInAt() != null)) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE, "电子票已核验，不可取消报名");
            }
            OrderEntity order = findOrderByRegistration(reg.getId());
            // 已支付订单需走退票流程
            if (order != null && Enums.OrderStatus.PAID.name().equals(order.getStatus())) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE, "付费票已支付，请申请退票");
            }
            // 条件更新报名为 CANCELLED（仅 CONFIRMED / PENDING_PAYMENT 可流转）
            if (registrationMapper.cancelIfActive(reg.getId(), now) == 0) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE);
            }
            // 作废关联电子票（仅 VALID 可作废）
            if (ticket != null && ticketMapper.voidByRegistration(reg.getId()) == 0) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE, "电子票状态已变化，取消失败");
            }
            if (order != null) {
                // 待支付订单顺手取消（已支付不会走到这里）
                orderMapper.cancelPending(order.getId());
            }
            // 数据库回补名额（remaining_quota + 1），提交后回写 Redis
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

    /**
     * 用户申请退票（已支付付费票，模拟原路退款）。
     *
     * <p>事务内行锁报名记录后校验归属、状态（REFUNDED 拒绝、仅 CONFIRMED 可退）、票种必须为付费票、
     * 未开场、电子票仍 VALID 且未核验、订单已支付；随后条件更新报名为 REFUNDED、作废电子票、
     * 标记订单已退款、写入退款记录、回补名额、发送通知并通知候补队列。事务提交后回写余票缓存。</p>
     *
     * @param userId         用户 ID
     * @param registrationId 报名记录 ID
     * @param reason         退票原因（空白时默认「用户申请退票」）
     * @return 退款结果（退款单号、订单号、金额、报名状态 REFUNDED）
     * @throws BizException 报名不存在（NOT_FOUND）、已退票/非已确认/免费票/已开场/已核验/订单未支付（NOT_REFUNDABLE）、
     *                      电子票状态已变化（NOT_CANCELLABLE）
     */
    public RefundResult refund(Long userId, Long registrationId, String reason) {
        AtomicReference<Long> ticketTypeRef = new AtomicReference<>();
        AtomicReference<Refund> refundRef = new AtomicReference<>();
        AtomicReference<String> orderNoRef = new AtomicReference<>();
        transactionTemplate.executeWithoutResult(status -> {
            // 行锁报名记录，避免与取消/核验/重复退票并发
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
            // 只有付费票需要退票；免费票直接取消即可
            if (ticketType == null || !Enums.TicketKind.PAID.name().equals(ticketType.getKind())) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE, "免费票无需退票，可直接取消报名");
            }
            EventSession session = sessionMapper.selectById(reg.getSessionId());
            LocalDateTime now = LocalDateTime.now();
            // 已开场不可退票
            if (session == null || !now.isBefore(session.getStartTime())) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE, "活动已开场，不可退票");
            }
            Ticket ticket = findTicketByRegistration(reg.getId());
            // 电子票必须仍为 VALID 且未核验
            if (ticket != null && (!Enums.TicketStatus.VALID.name().equals(ticket.getStatus()) || ticket.getCheckedInAt() != null)) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE, "电子票已核验或已失效，不可退票");
            }
            OrderEntity order = findOrderByRegistration(reg.getId());
            if (order == null || !Enums.OrderStatus.PAID.name().equals(order.getStatus())) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE, "订单未支付或已退款，不可退票");
            }
            // 条件更新报名为 REFUNDED（仅 CONFIRMED 可流转）
            if (registrationMapper.refundIfConfirmed(reg.getId(), now) == 0) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE);
            }
            // 作废电子票（仅 VALID 可作废）
            if (ticket != null && ticketMapper.voidByRegistration(reg.getId()) == 0) {
                throw new BizException(ErrorCode.NOT_CANCELLABLE, "电子票状态已变化，退票失败");
            }
            // 条件更新订单为 REFUNDED（仅 PAID 可流转）
            if (orderMapper.markRefunded(order.getId()) == 0) {
                throw new BizException(ErrorCode.NOT_REFUNDABLE);
            }
            // 写入模拟退款流水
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
            // 数据库回补名额，提交后回写 Redis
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
     *
     * <p>幂等：订单不存在、非 PENDING_PAYMENT 或尚未到支付截止时间时不做任何事并返回 false；
     * 实际取消后以数据库真值回写余票缓存。</p>
     *
     * @param orderId 订单 ID
     * @return 是否实际执行了过期取消
     */
    public boolean expireOrder(Long orderId) {
        AtomicReference<Long> ticketTypeRef = new AtomicReference<>();
        Boolean done = transactionTemplate.execute(status -> {
            // 行锁订单，避免与支付并发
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
     *
     * <p>取消待支付订单、过期待支付报名、回补名额、发送超时取消通知并唤醒候补队列。</p>
     *
     * @param order 已加行锁的订单（状态应为 PENDING_PAYMENT）
     * @param now   当前时间
     * @return 是否成功取消；订单或报名状态已不符合时可视为已处理并返回 false
     */
    private boolean cancelExpiredOrderInTx(OrderEntity order, LocalDateTime now) {
        // 条件更新订单为 CANCELLED（仅 PENDING_PAYMENT 可流转）
        if (orderMapper.cancelPending(order.getId()) == 0) {
            return false;
        }
        // 条件更新报名为 EXPIRED（仅 PENDING_PAYMENT 可流转）
        int expired = registrationMapper.expirePending(order.getRegistrationId());
        if (expired == 0) {
            return false;
        }
        // 数据库回补名额，由调用方在事务提交后回写 Redis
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
     *
     * @param userId       用户 ID
     * @param sessionId    场次 ID
     * @param ticketTypeId 票种 ID
     * @return 前置校验结果（含剩余名额与是否售罄）
     * @throws BizException 校验不通过的各类业务异常，与 {@link #register} 一致
     */
    public RegistrationPrecheck precheck(Long userId, Long sessionId, Long ticketTypeId) {
        RegContext ctx = loadAndValidateForRegister(sessionId, ticketTypeId);
        checkDuplicate(userId, ctx.session());
        checkTimeConflict(userId, ctx.session());
        checkLimit(userId, ctx.ticketType());
        // 重新查一次票种与场地，保证余票与场地名为最新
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
     *
     * @param registrationId 报名记录 ID
     * @param message       附加提示文案
     * @return 报名结果
     * @throws BizException 报名记录不存在（NOT_FOUND）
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
     *
     * @param eventId        活动 ID
     * @param sessionId      场次 ID
     * @param ticketTypeId   票种 ID
     * @param eventTitle     活动标题
     * @param venueName      场地名称（场次未绑定场地时为 null）
     * @param startTime      场次开始时间
     * @param endTime        场次结束时间
     * @param ticketTypeName 票种名称
     * @param kind           票种类型：FREE 免费票 / PAID 付费票
     * @param price          票价
     * @param remainingQuota 当前剩余名额
     * @param totalQuota     总名额
     * @param maxPerUser     每人限购数量
     * @param soldOut        是否已售罄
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

    /**
     * 分页查询当前用户的报名列表（按创建时间倒序）。
     *
     * @param userId 用户 ID
     * @param status 可选报名状态过滤（空白不过滤）
     * @param page   页码（从 1 开始）
     * @param size   每页条数
     * @return 分页的报名视图
     */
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

    /**
     * 查询当前用户拥有的单条报名详情。
     *
     * @param userId         当前用户 ID
     * @param registrationId 报名记录 ID
     * @return 报名视图
     * @throws BizException 报名记录不存在或不属于当前用户（NOT_FOUND）
     */
    public RegistrationView getMyRegistration(Long userId, Long registrationId) {
        Registration reg = registrationMapper.selectById(registrationId);
        if (reg == null || !reg.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "报名记录不存在");
        }
        return toRegistrationView(reg);
    }

    /**
     * 把报名实体组装为前端展示用的视图：关联活动、场次、场地、票种、电子票、订单信息，
     * 计算当前是否可取消 / 可退票，并为 VALID 电子票生成二维码内容与图片。
     *
     * @param reg 报名实体
     * @return 报名视图
     */
    public RegistrationView toRegistrationView(Registration reg) {
        Event event = eventMapper.selectById(reg.getEventId());
        EventSession session = sessionMapper.selectById(reg.getSessionId());
        TicketType ticketType = ticketTypeMapper.selectById(reg.getTicketTypeId());
        Venue venue = session != null && session.getVenueId() != null ? venueMapper.selectById(session.getVenueId()) : null;
        Ticket ticket = findTicketByRegistration(reg.getId());
        OrderEntity order = findOrderByRegistration(reg.getId());
        LocalDateTime now = LocalDateTime.now();

        // 是否未开场（取消/退票的时间前提）
        boolean beforeStart = session != null && now.isBefore(session.getStartTime());
        // 电子票是否仍有效且未核验
        boolean ticketValid = ticket != null && Enums.TicketStatus.VALID.name().equals(ticket.getStatus())
                && ticket.getCheckedInAt() == null;
        // 订单是否已支付
        boolean paid = order != null && Enums.OrderStatus.PAID.name().equals(order.getStatus());
        // 是否为待支付报名（对应订单仍为待支付或尚未生成）
        boolean unpaidPending = Enums.RegistrationStatus.PENDING_PAYMENT.name().equals(reg.getStatus())
                && (order == null || Enums.OrderStatus.PENDING_PAYMENT.name().equals(order.getStatus()));
        // 可取消：未开场，且（未支付的待支付报名）或（已确认的免费票且电子票有效）
        boolean cancellable = beforeStart && ((unpaidPending)
                || (Enums.RegistrationStatus.CONFIRMED.name().equals(reg.getStatus()) && ticketValid && !paid));
        // 可退票：未开场、已确认、电子票有效未核验、订单已支付、票种为付费票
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

    /**
     * 为报名记录生成一张 VALID 状态电子票（须在报名事务内调用）。
     *
     * @param reg 报名记录（需已有 ID）
     * @param now 当前时间
     * @return 已落库的电子票实体
     */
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

    /**
     * 根据已有报名记录重建报名结果（幂等重放 / AI 重复确认真实报名结果）。
     *
     * @param reg     已有报名记录
     * @param message 附加提示文案
     * @return 报名结果
     */
    private RegisterResult buildExistingResult(Registration reg, String message) {
        Ticket ticket = findTicketByRegistration(reg.getId());
        OrderEntity order = findOrderByRegistration(reg.getId());
        String qrContent = null;
        String qrImage = null;
        // 仅 VALID 电子票返回二维码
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

    /**
     * 按报名幂等键查询已有报名记录。
     *
     * @param key 报名幂等键
     * @return 报名记录；不存在时返回 null
     */
    private Registration findByIdempotencyKey(String key) {
        return registrationMapper.selectOne(new LambdaQueryWrapper<Registration>()
                .eq(Registration::getIdempotencyKey, key));
    }

    /**
     * 按报名记录查询关联电子票。
     *
     * @param registrationId 报名记录 ID
     * @return 电子票；不存在时返回 null
     */
    private Ticket findTicketByRegistration(Long registrationId) {
        return ticketMapper.selectOne(new LambdaQueryWrapper<Ticket>().eq(Ticket::getRegistrationId, registrationId));
    }

    /**
     * 按报名记录查询关联订单。
     *
     * @param registrationId 报名记录 ID
     * @return 订单；不存在时返回 null
     */
    private OrderEntity findOrderByRegistration(Long registrationId) {
        return orderMapper.selectOne(new LambdaQueryWrapper<OrderEntity>().eq(OrderEntity::getRegistrationId, registrationId));
    }

    /**
     * 事务提交后以数据库余票真值回写 Redis 余票缓存（不做增量调整）。
     *
     * @param ticketTypeId 票种 ID（null 时忽略）
     */
    private void syncQuotaFromDb(Long ticketTypeId) {
        if (ticketTypeId == null) {
            return;
        }
        TicketType fresh = ticketTypeMapper.selectById(ticketTypeId);
        if (fresh != null) {
            redisQuota.syncQuota(ticketTypeId, fresh.getRemainingQuota());
        }
    }

    /**
     * 字符串去空白，空白串视为 null。
     *
     * @param s 原始字符串
     * @return 去空白后的字符串或 null
     */
    private static String normalize(String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip();
        return t.isEmpty() ? null : t;
    }

    /**
     * 报名校验通过后的上下文（活动、场次、票种）。
     *
     * @param event      活动
     * @param session    场次
     * @param ticketType 票种
     */
    private record RegContext(Event event, EventSession session, TicketType ticketType) {
    }
}
