package org.yeyushengfaning.campuseventandeticketingplatform;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.EventDtos.TicketTypeUpdateRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.CheckinRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.CheckinResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.OperationResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.PayResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RefundResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegisterRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.RegisterResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.WaitlistRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.TicketDtos.WaitlistResult;
import org.yeyushengfaning.campuseventandeticketingplatform.service.QrCodeService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.RedisQuotaSupport;
import org.yeyushengfaning.campuseventandeticketingplatform.service.RegistrationService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.ScheduleService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.TicketService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.WaitlistService;
import org.yeyushengfaning.campuseventandeticketingplatform.support.DbReset;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Service 层集成测试（连接本地 MySQL 测试库 + Redis）：验证报名状态流转、名额不变量、
 * 取消/退票回补、候补通知、订单超时、核验防重复、时间冲突、限购与并发防超卖。
 *
 * <p>种子数据要点：用户 6~10 为参与者；用户 4(verifier1) 负责场次 1/3/5；用户 5(verifier2) 负责场次 2/7；
 * 用户 2(organizer1) 负责活动 1/2/5；用户 3(organizer2) 负责活动 3/4；用户 1 为运营。
 * 场次 1(活动1 12-26 19:00~21:00，票种1 免费名额100余99、票种2 付费39元名额20)；场次 3(活动2 12-24 14:00~16:00，票种4 免费)；
 * 场次 5(活动3 12-24 14:30~17:00，票种6 免费名额50 每人限购1)。</p>
 */
@SpringBootTest
@ActiveProfiles("test")
class RegistrationIntegrationTest {

    @Autowired
    private RegistrationService registrationService;
    @Autowired
    private TicketService ticketService;
    @Autowired
    private WaitlistService waitlistService;
    @Autowired
    private ScheduleService scheduleService;
    @Autowired
    private QrCodeService qrCodeService;
    @Autowired
    private RedisQuotaSupport redisQuota;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private DbReset dbReset;

    @BeforeEach
    void setUp() {
        dbReset.reset();
    }

    // ------------------------------------------------------------------ 免费票报名

    @Test
    void freeRegistration_createsConfirmedRegistrationTicketAndNotification_andDeductsQuota() {
        RegisterResult r = registrationService.register(7L, new RegisterRequest(1L, 1L, "free-k1"));

        assertNotNull(r.registrationId());
        assertEquals(Enums.RegistrationStatus.CONFIRMED.name(), r.status());
        assertNotNull(r.ticketNo());
        assertNotNull(r.qrContent());
        assertTrue(r.qrContent().startsWith(QrCodeService.PREFIX));
        assertTrue(r.qrImageBase64().startsWith("data:image/png;base64,"));
        assertNull(r.orderNo());

        assertEquals(0, remaining(1L), 98, "免费票报名应扣减 1 个名额");
        assertEquals(1, count("SELECT COUNT(*) FROM tickets WHERE registration_id = ? AND status = 'VALID'", r.registrationId()));
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = 7 AND type = 'REGISTRATION_SUCCESS' AND biz_id = ?", r.registrationId()));
        assertEquals(98, redisQuota.cachedQuota(1L), "报名成功后 Redis 余票缓存应与数据库一致");
    }

    @Test
    void failedRegistration_evictsQuotaCache_andRebuildsFromDbOnNextRequest() {
        // 人为制造「缓存有票、数据库没票」的不一致：Redis 预扣会成功，数据库条件更新会失败
        jdbc.update("UPDATE ticket_types SET remaining_quota = 0 WHERE id = 1");
        redisQuota.syncQuota(1L, 5);
        assertEquals(5, redisQuota.cachedQuota(1L));

        BizException e = assertThrows(BizException.class,
                () -> registrationService.register(7L, new RegisterRequest(1L, 1L, "cache-fail-1")));
        assertEquals(ErrorCode.SOLD_OUT, e.getErrorCode());
        assertEquals(0, remaining(1L), "数据库条件更新失败后余量不变");
        assertNull(redisQuota.cachedQuota(1L), "失败路径应直接删除缓存键，不做增量回滚");
        assertEquals(0, count("SELECT COUNT(*) FROM registrations WHERE idempotency_key = 'cache-fail-1'"));

        // 数据库恢复一个名额后，下一次报名应因缓存缺失直接走数据库并成功，随后以数据库真值重建缓存
        jdbc.update("UPDATE ticket_types SET remaining_quota = 1 WHERE id = 1");
        RegisterResult r = registrationService.register(7L, new RegisterRequest(1L, 1L, "cache-fail-2"));
        assertEquals(Enums.RegistrationStatus.CONFIRMED.name(), r.status());
        assertEquals(0, remaining(1L));
        assertEquals(0, redisQuota.cachedQuota(1L), "成功路径应以数据库真值重建缓存");
    }

    @Test
    void idempotentReplay_returnsSameRegistration_withoutDoubleDeduct() {
        RegisterResult first = registrationService.register(7L, new RegisterRequest(1L, 1L, "free-idem-1"));
        RegisterResult second = registrationService.register(7L, new RegisterRequest(1L, 1L, "free-idem-1"));
        RegisterResult third = registrationService.register(7L, new RegisterRequest(1L, 1L, "free-idem-1"));

        assertEquals(first.registrationId(), second.registrationId());
        assertEquals(first.registrationId(), third.registrationId());
        assertEquals(first.ticketNo(), third.ticketNo());
        assertEquals(1, count("SELECT COUNT(*) FROM registrations WHERE idempotency_key = 'free-idem-1'"));
        assertEquals(98, remaining(1L));
        assertEquals(1, count("SELECT COUNT(*) FROM tickets WHERE registration_id = ?", first.registrationId()));
    }

    @Test
    void duplicateRegistrationOnSameSession_isRejected_with1002_evenForDifferentTicketType() {
        registrationService.register(7L, new RegisterRequest(1L, 1L, "dup-k1"));

        BizException e = assertThrows(BizException.class,
                () -> registrationService.register(7L, new RegisterRequest(1L, 2L, "dup-k2")));
        assertEquals(ErrorCode.DUPLICATE_REGISTRATION, e.getErrorCode());
        assertEquals(20, remaining(2L), "被拒绝的报名不能扣减名额");
        assertEquals(98, remaining(1L));
    }

    @Test
    void timeConflict_isRejected_with1003_andConflictInfo() {
        registrationService.register(8L, new RegisterRequest(3L, 4L, "conflict-1"));
        BizException e = assertThrows(BizException.class,
                () -> registrationService.register(8L, new RegisterRequest(5L, 6L, "conflict-2")));
        assertEquals(ErrorCode.TIME_CONFLICT, e.getErrorCode());
        assertTrue(e.getMessage().contains("Java 后端开发实战讲座"));
        assertNotNull(e.getData());
        assertEquals(50, remaining(6L), "冲突报名不能扣减名额");
    }

    @Test
    void limitExceeded_isRejected_with1004() {
        // 构造该用户已有一条约占同一票种的生效记录，再报名时命中每人限购校验
        jdbc.update("INSERT INTO registrations (registration_no, user_id, event_id, session_id, ticket_type_id, status, created_at, updated_at) " +
                "VALUES ('SYN-LIMIT-1', 10, 3, 1, 6, 'PENDING_PAYMENT', NOW(), NOW())");

        BizException e = assertThrows(BizException.class,
                () -> registrationService.register(10L, new RegisterRequest(5L, 6L, "limit-1")));
        assertEquals(ErrorCode.LIMIT_EXCEEDED, e.getErrorCode());
        assertEquals(50, remaining(6L));
    }

    @Test
    void deadlinePassed_isRejected_with1005() {
        jdbc.update("UPDATE event_sessions SET registration_deadline = DATE_SUB(NOW(), INTERVAL 1 MINUTE) WHERE id = 1");

        BizException e = assertThrows(BizException.class,
                () -> registrationService.register(7L, new RegisterRequest(1L, 1L, "deadline-1")));
        assertEquals(ErrorCode.DEADLINE_PASSED, e.getErrorCode());
        assertEquals(99, remaining(1L));
    }

    // ------------------------------------------------------------------ 取消 / 退票

    @Test
    void cancelFreeRegistration_voidsTicketRestoresQuota_andBlocksSecondCancel() {
        RegisterResult r = registrationService.register(7L, new RegisterRequest(1L, 1L, "cancel-k1"));
        assertEquals(98, remaining(1L));

        OperationResult op = registrationService.cancel(7L, r.registrationId());
        assertEquals("CANCELLED", op.status());
        assertEquals(Enums.RegistrationStatus.CANCELLED.name(), regStatus(r.registrationId()));
        assertEquals("VOID", jdbc.queryForObject("SELECT status FROM tickets WHERE registration_id = ?", String.class, r.registrationId()));
        assertEquals(99, remaining(1L), "取消后应回补名额");
        assertEquals(99, redisQuota.cachedQuota(1L));
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = 7 AND type = 'REGISTRATION_CANCELLED'"));

        BizException e = assertThrows(BizException.class, () -> registrationService.cancel(7L, r.registrationId()));
        assertEquals(ErrorCode.NOT_CANCELLABLE, e.getErrorCode());
        assertEquals(99, remaining(1L));

        // 取消后允许重新报名
        RegisterResult again = registrationService.register(7L, new RegisterRequest(1L, 1L, "cancel-k2"));
        assertEquals(Enums.RegistrationStatus.CONFIRMED.name(), again.status());
        assertEquals(98, remaining(1L));
    }

    @Test
    void cancelUnpaidPaidRegistration_cancelsOrderAndRestoresQuota() {
        RegisterResult r = registrationService.register(7L, new RegisterRequest(1L, 2L, "cancel-paid-1"));
        assertEquals(Enums.RegistrationStatus.PENDING_PAYMENT.name(), r.status());
        assertEquals(19, remaining(2L));

        registrationService.cancel(7L, r.registrationId());
        assertEquals(Enums.RegistrationStatus.CANCELLED.name(), regStatus(r.registrationId()));
        assertEquals("CANCELLED", jdbc.queryForObject("SELECT status FROM orders WHERE registration_id = ?", String.class, r.registrationId()));
        assertEquals(20, remaining(2L));
        assertEquals(0, count("SELECT COUNT(*) FROM tickets WHERE registration_id = ?", r.registrationId()));
    }

    @Test
    void paidOrder_payIdempotent_thenRefundRestoresQuota() {
        RegisterResult reg = registrationService.register(8L, new RegisterRequest(1L, 2L, "paid-k1"));
        String orderNo = reg.orderNo();
        assertEquals(new BigDecimal("39.00"), reg.orderAmount());
        assertEquals(19, remaining(2L));

        PayResult paid = registrationService.pay(8L, orderNo, "pay-key-1");
        assertEquals(Enums.OrderStatus.PAID.name(), paid.status());
        assertNotNull(paid.ticketNo());
        assertTrue(paid.qrContent().startsWith(QrCodeService.PREFIX));
        assertEquals(Enums.RegistrationStatus.CONFIRMED.name(), regStatus(reg.registrationId()));
        assertEquals(1, count("SELECT COUNT(*) FROM payment_records WHERE order_id = (SELECT id FROM orders WHERE order_no = ?)", orderNo));

        // 相同幂等键重复支付：返回原支付结果，不重复出票/扣款
        PayResult replay = registrationService.pay(8L, orderNo, "pay-key-1");
        assertEquals(paid.paymentNo(), replay.paymentNo());
        assertEquals(paid.ticketNo(), replay.ticketNo());
        assertEquals(1, count("SELECT COUNT(*) FROM payment_records WHERE order_id = (SELECT id FROM orders WHERE order_no = ?)", orderNo));
        assertEquals(1, count("SELECT COUNT(*) FROM tickets WHERE registration_id = ?", reg.registrationId()));

        // 不同幂等键重复支付：明确拒绝
        BizException paidAgain = assertThrows(BizException.class, () -> registrationService.pay(8L, orderNo, "pay-key-2"));
        assertEquals(ErrorCode.ALREADY_PAID, paidAgain.getErrorCode());

        // 已支付的付费票不能走取消，只能退票
        BizException cancelPaid = assertThrows(BizException.class, () -> registrationService.cancel(8L, reg.registrationId()));
        assertEquals(ErrorCode.NOT_CANCELLABLE, cancelPaid.getErrorCode());

        RefundResult refund = registrationService.refund(8L, reg.registrationId(), "行程冲突");
        assertEquals(Enums.RegistrationStatus.REFUNDED.name(), refund.status());
        assertEquals(new BigDecimal("39.00"), refund.amount());
        assertEquals(20, remaining(2L), "退票成功后应回补名额");
        assertEquals(Enums.RegistrationStatus.REFUNDED.name(), regStatus(reg.registrationId()));
        assertEquals("REFUNDED", jdbc.queryForObject("SELECT status FROM orders WHERE order_no = ?", String.class, orderNo));
        assertEquals("VOID", jdbc.queryForObject("SELECT status FROM tickets WHERE registration_id = ?", String.class, reg.registrationId()));
        assertEquals(1, count("SELECT COUNT(*) FROM refunds WHERE registration_id = ? AND status = 'SUCCESS'", reg.registrationId()));

        BizException refundAgain = assertThrows(BizException.class,
                () -> registrationService.refund(8L, reg.registrationId(), "重复"));
        assertEquals(ErrorCode.NOT_REFUNDABLE, refundAgain.getErrorCode());
        assertEquals(20, remaining(2L));
    }

    @Test
    void refundFreeTicket_isRejected_with1011() {
        RegisterResult reg = registrationService.register(7L, new RegisterRequest(1L, 1L, "free-refund"));
        BizException e = assertThrows(BizException.class, () -> registrationService.refund(7L, reg.registrationId(), "x"));
        assertEquals(ErrorCode.NOT_REFUNDABLE, e.getErrorCode());
        assertTrue(e.getMessage().contains("免费票"));
    }

    @Test
    void cancelOrRefund_afterCheckinOrStart_isBlocked() {
        // 已核验的付费票不可退票
        RegisterResult paid = registrationService.register(8L, new RegisterRequest(1L, 2L, "chk-refund"));
        PayResult pay = registrationService.pay(8L, paid.orderNo(), "chk-refund-pay");
        ticketService.checkin(4L, new CheckinRequest(1L, pay.qrContent(), null, "device"));
        BizException afterCheckin = assertThrows(BizException.class,
                () -> registrationService.refund(8L, paid.registrationId(), "x"));
        assertEquals(ErrorCode.NOT_REFUNDABLE, afterCheckin.getErrorCode());
        assertEquals(19, remaining(2L));

        // 已开场的免费报名不可取消
        RegisterResult free = registrationService.register(9L, new RegisterRequest(1L, 1L, "after-start"));
        jdbc.update("UPDATE event_sessions SET start_time = DATE_SUB(NOW(), INTERVAL 30 MINUTE), " +
                "end_time = DATE_SUB(NOW(), INTERVAL 10 MINUTE), registration_deadline = DATE_SUB(NOW(), INTERVAL 2 HOUR) WHERE id = 1");
        BizException afterStart = assertThrows(BizException.class, () -> registrationService.cancel(9L, free.registrationId()));
        assertEquals(ErrorCode.NOT_CANCELLABLE, afterStart.getErrorCode());
    }

    // ------------------------------------------------------------------ 候补

    @Test
    void waitlist_joinNotifyFulfillFlow() {
        // 把票种 6 名额调为 1，方便制造满额
        scheduleService.updateTicketType(3L, 6L, new TicketTypeUpdateRequest(null, null, 1, null));
        assertEquals(1, remaining(6L));
        assertEquals(1, count("SELECT COUNT(*) FROM ticket_inventory_audits WHERE ticket_type_id = 6 AND old_total_quota = 50 AND new_total_quota = 1 AND operator_id = 3"));

        // 用户 6 抢到最后 1 个名额
        RegisterResult holder = registrationService.register(6L, new RegisterRequest(5L, 6L, "wl-holder"));
        assertEquals(0, remaining(6L));

        // 用户 8、9 依次候补
        WaitlistResult w1 = waitlistService.join(8L, new WaitlistRequest(5L, 6L));
        WaitlistResult w2 = waitlistService.join(9L, new WaitlistRequest(5L, 6L));
        assertEquals(1, w1.position());
        assertEquals(2, w2.position());
        assertEquals(Enums.RegistrationStatus.WAITLISTED.name(), regStatus(w1.registrationId()));
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = 8 AND type = 'WAITLIST_JOINED'"));

        BizException waitAgain = assertThrows(BizException.class, () -> waitlistService.join(8L, new WaitlistRequest(5L, 6L)));
        assertEquals(ErrorCode.ALREADY_WAITLISTED, waitAgain.getErrorCode());

        // 用户 6 取消：名额释放给队首用户 8 发通知，不锁名额
        registrationService.cancel(6L, holder.registrationId());
        assertEquals(1, remaining(6L));
        assertEquals("NOTIFIED", jdbc.queryForObject("SELECT status FROM waitlist_entries WHERE id = ?", String.class, w1.waitlistId()));
        assertEquals("WAITING", jdbc.queryForObject("SELECT status FROM waitlist_entries WHERE id = ?", String.class, w2.waitlistId()));
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = 8 AND type = 'WAITLIST_AVAILABLE'"));
        assertEquals(0, count("SELECT COUNT(*) FROM notifications WHERE user_id = 9 AND type = 'WAITLIST_AVAILABLE'"));

        // 用户 8 重新报名成功：候补兑现，仍限制 1 个名额
        RegisterResult converted = registrationService.register(8L, new RegisterRequest(5L, 6L, "wl-convert"));
        assertEquals(Enums.RegistrationStatus.CONFIRMED.name(), converted.status());
        assertEquals(0, remaining(6L));
        Map<String, Object> entry = jdbc.queryForMap("SELECT status, registration_id FROM waitlist_entries WHERE id = ?", w1.waitlistId());
        assertEquals("FULFILLED", entry.get("status"));
        assertEquals(converted.registrationId(), ((Number) entry.get("registration_id")).longValue());
        // 旧的 WAITLISTED 报名记录被取消，只保留一条生效报名
        assertEquals(1, count("SELECT COUNT(*) FROM registrations WHERE user_id = 8 AND session_id = 5 AND status = 'CONFIRMED'"));
        assertEquals(0, count("SELECT COUNT(*) FROM registrations WHERE user_id = 8 AND session_id = 5 AND status = 'WAITLISTED'"));

        // 用户 8 再取消，这次轮到用户 9 收到通知
        registrationService.cancel(8L, converted.registrationId());
        assertEquals("NOTIFIED", jdbc.queryForObject("SELECT status FROM waitlist_entries WHERE id = ?", String.class, w2.waitlistId()));
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = 9 AND type = 'WAITLIST_AVAILABLE'"));
    }

    @Test
    void waitlist_cancelByUser_cancelsRegistration() {
        scheduleService.updateTicketType(3L, 6L, new TicketTypeUpdateRequest(null, null, 1, null));
        registrationService.register(6L, new RegisterRequest(5L, 6L, "wl2-holder"));
        WaitlistResult w = waitlistService.join(8L, new WaitlistRequest(5L, 6L));

        OperationResult op = waitlistService.cancel(8L, w.waitlistId());
        assertEquals("CANCELLED", op.status());
        assertEquals("CANCELLED", jdbc.queryForObject("SELECT status FROM waitlist_entries WHERE id = ?", String.class, w.waitlistId()));
        assertEquals("CANCELLED", regStatus(w.registrationId()));
        // 用户 8 已无生效候补，可再次候补
        assertThrows(BizException.class, () -> waitlistService.cancel(9L, w.waitlistId()));
        WaitlistResult again = waitlistService.join(8L, new WaitlistRequest(5L, 6L));
        assertNotNull(again.waitlistId());
    }

    @Test
    void waitlist_whenQuotaAvailable_isRejected_with1016() {
        BizException e = assertThrows(BizException.class, () -> waitlistService.join(8L, new WaitlistRequest(1L, 1L)));
        assertEquals(ErrorCode.WAITLIST_NOT_NEEDED, e.getErrorCode());
    }

    // ------------------------------------------------------------------ 订单超时

    @Test
    void expiredOrder_payRejected_with1009_andReleasesQuotaAndNotifiesWaitlist() {
        scheduleService.updateTicketType(2L, 2L, new TicketTypeUpdateRequest(null, null, 1, null));
        RegisterResult reg = registrationService.register(8L, new RegisterRequest(1L, 2L, "exp-holder"));
        assertEquals(0, remaining(2L));
        WaitlistResult w = waitlistService.join(9L, new WaitlistRequest(1L, 2L));

        jdbc.update("UPDATE orders SET expire_at = DATE_SUB(NOW(), INTERVAL 1 MINUTE) WHERE order_no = ?", reg.orderNo());
        BizException e = assertThrows(BizException.class, () -> registrationService.pay(8L, reg.orderNo(), "exp-pay"));
        assertEquals(ErrorCode.ORDER_EXPIRED, e.getErrorCode());

        assertEquals("CANCELLED", jdbc.queryForObject("SELECT status FROM orders WHERE order_no = ?", String.class, reg.orderNo()));
        assertEquals("EXPIRED", regStatus(reg.registrationId()));
        assertEquals(1, remaining(2L), "超时取消应回补名额");
        assertEquals(0, count("SELECT COUNT(*) FROM tickets WHERE registration_id = ?", reg.registrationId()));
        assertEquals(0, count("SELECT COUNT(*) FROM payment_records WHERE order_id = (SELECT id FROM orders WHERE order_no = ?)", reg.orderNo()));
        assertEquals("NOTIFIED", jdbc.queryForObject("SELECT status FROM waitlist_entries WHERE id = ?", String.class, w.waitlistId()));
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = 9 AND type = 'WAITLIST_AVAILABLE'"));
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = 8 AND type = 'REGISTRATION_CANCELLED'"));

        // 已取消订单再次支付仍然拒绝
        BizException again = assertThrows(BizException.class, () -> registrationService.pay(8L, reg.orderNo(), "exp-pay-2"));
        assertEquals(ErrorCode.ORDER_EXPIRED, again.getErrorCode());
        assertEquals(1, remaining(2L));
    }

    @Test
    void expireOrder_bySchedulerMethod_isIdempotent() {
        RegisterResult reg = registrationService.register(9L, new RegisterRequest(1L, 2L, "exp-service"));
        Long orderId = jdbc.queryForObject("SELECT id FROM orders WHERE order_no = ?", Long.class, reg.orderNo());

        // 未到期不处理
        assertFalse(registrationService.expireOrder(orderId));
        assertEquals("PENDING_PAYMENT", jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId));

        jdbc.update("UPDATE orders SET expire_at = DATE_SUB(NOW(), INTERVAL 1 MINUTE) WHERE id = ?", orderId);
        assertTrue(registrationService.expireOrder(orderId));
        assertFalse(registrationService.expireOrder(orderId));
        assertEquals(20, remaining(2L));
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = 9 AND type = 'REGISTRATION_CANCELLED'"));
    }

    // ------------------------------------------------------------------ 核验

    @Test
    void checkin_success_thenDuplicateIsBlockedWithoutOverwritingRecord() {
        RegisterResult reg = registrationService.register(7L, new RegisterRequest(1L, 1L, "chk-1"));
        CheckinResult first = ticketService.checkin(4L, new CheckinRequest(1L, reg.qrContent(), null, "camera-01"));
        assertEquals("SUCCESS", first.result());
        assertEquals(reg.ticketNo(), first.ticketNo());
        assertEquals("USED", jdbc.queryForObject("SELECT status FROM tickets WHERE registration_id = ?", String.class, reg.registrationId()));
        Map<String, Object> record = jdbc.queryForMap("SELECT verifier_id, device_info, checked_in_at FROM checkin_records WHERE ticket_id = ?", first.ticketId());
        assertEquals(4L, ((Number) record.get("verifier_id")).longValue());
        assertEquals("camera-01", record.get("device_info"));
        Object firstTime = record.get("checked_in_at");

        // 重复扫码：返回 1006 + 首次核验时间，且不覆盖记录、不新增记录
        BizException e = assertThrows(BizException.class,
                () -> ticketService.checkin(4L, new CheckinRequest(1L, reg.qrContent(), null, "camera-02")));
        assertEquals(ErrorCode.ALREADY_CHECKED_IN, e.getErrorCode());
        assertEquals(1, count("SELECT COUNT(*) FROM checkin_records WHERE ticket_id = ?", first.ticketId()));
        Map<String, Object> after = jdbc.queryForMap("SELECT device_info, checked_in_at FROM checkin_records WHERE ticket_id = ?", first.ticketId());
        assertEquals("camera-01", after.get("device_info"));
        assertEquals(firstTime, after.get("checked_in_at"));

        // 核验后不可取消报名
        BizException cancel = assertThrows(BizException.class, () -> registrationService.cancel(7L, reg.registrationId()));
        assertEquals(ErrorCode.NOT_CANCELLABLE, cancel.getErrorCode());
    }

    @Test
    void checkin_manualTicketNo_andValidationErrors() {
        // 手动票号兜底：种子票 TK26121800000002 属于场次 3，verifier1 负责场次 3
        CheckinResult manual = ticketService.checkin(4L, new CheckinRequest(3L, null, "TK26121800000002", "manual-input"));
        assertEquals("SUCCESS", manual.result());
        assertEquals("TK26121800000002", manual.ticketNo());

        // 非本场次门票：种子票 TK26121800000001 属于场次 1，拿到场次 3 核验应被拒绝
        BizException wrongSession = assertThrows(BizException.class,
                () -> ticketService.checkin(4L, new CheckinRequest(3L, null, "TK26121800000001", null)));
        assertEquals(ErrorCode.WRONG_SESSION, wrongSession.getErrorCode());

        // 未被分配到该场次：verifier2 未被分配到场次 1
        BizException forbidden = assertThrows(BizException.class,
                () -> ticketService.checkin(5L, new CheckinRequest(1L, qrCodeService.qrContent("TK26121800000001"), null, null)));
        assertEquals(ErrorCode.FORBIDDEN, forbidden.getErrorCode());

        // 不存在的票号
        BizException unknown = assertThrows(BizException.class,
                () -> ticketService.checkin(4L, new CheckinRequest(1L, null, "TK-NOT-EXIST", null)));
        assertEquals(ErrorCode.TICKET_INVALID, unknown.getErrorCode());

        // 伪造签名的二维码
        BizException forged = assertThrows(BizException.class,
                () -> ticketService.checkin(4L, new CheckinRequest(1L, QrCodeService.PREFIX + "TK26121800000001.forged-signature", null, null)));
        assertEquals(ErrorCode.TICKET_INVALID, forged.getErrorCode());

        // 参数缺失
        BizException empty = assertThrows(BizException.class, () -> ticketService.checkin(4L, new CheckinRequest(1L, null, null, null)));
        assertEquals(ErrorCode.BAD_REQUEST, empty.getErrorCode());
    }

    @Test
    void checkin_voidedTicket_isRejectedWith1007() {
        RegisterResult reg = registrationService.register(9L, new RegisterRequest(1L, 1L, "chk-void"));
        registrationService.cancel(9L, reg.registrationId());
        BizException e = assertThrows(BizException.class,
                () -> ticketService.checkin(4L, new CheckinRequest(1L, reg.qrContent(), null, null)));
        assertEquals(ErrorCode.TICKET_INVALID, e.getErrorCode());
        assertTrue(e.getMessage().contains("作废") || e.getMessage().contains("退票"));
    }

    @Test
    void qrContent_containsOnlyTicketNoAndSignature_withoutPersonalInfo() {
        RegisterResult r = registrationService.register(7L, new RegisterRequest(1L, 1L, "qr-privacy"));
        String qr = r.qrContent();
        assertEquals(r.ticketNo(), qrCodeService.verifyAndExtractTicketNo(qr));
        assertFalse(qr.contains("student1"));
        assertFalse(qr.contains("20240001"));
        assertFalse(qr.contains("叶蓬"));
        assertThrows(BizException.class, () -> qrCodeService.verifyAndExtractTicketNo(qr + "x"));
        assertThrows(BizException.class, () -> qrCodeService.verifyAndExtractTicketNo("plain-ticket-no"));
    }

    // ------------------------------------------------------------------ 并发

    @Test
    void concurrentRegistrations_neverOversell() throws Exception {
        int quota = 5;
        int threads = 20;
        scheduleService.updateTicketType(3L, 6L, new TicketTypeUpdateRequest(null, null, quota, null));
        for (int i = 0; i < threads; i++) {
            jdbc.update("INSERT INTO users (username, password_hash, role, status, nickname, created_at, updated_at) " +
                            "VALUES (?, 'x', 'PARTICIPANT', 'ACTIVE', ?, NOW(), NOW())",
                    "loaduser" + i, "压测用户" + i);
        }
        List<Long> userIds = jdbc.queryForList(
                "SELECT id FROM users WHERE username LIKE 'loaduser%' ORDER BY id", Long.class);
        assertEquals(threads, userIds.size());

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final Long uid = userIds.get(i);
            Callable<Object> task = () -> {
                ready.countDown();
                gate.await(10, TimeUnit.SECONDS);
                try {
                    RegisterResult r = registrationService.register(uid, new RegisterRequest(5L, 6L, null));
                    System.out.printf("[抢票成功] %s userId=%d registrationId=%d%n",
                            Thread.currentThread().getName(), uid, r.registrationId());
                    return r;
                } catch (BizException e) {
                    System.out.printf("[抢票失败] %s userId=%d code=%s msg=%s%n",
                            Thread.currentThread().getName(), uid, e.getErrorCode(), e.getMessage());
                    return e;
                }
            };
            futures.add(pool.submit(task));
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        gate.countDown();
        int success = 0;
        int soldOut = 0;
        for (Future<Object> f : futures) {
            Object o = f.get(60, TimeUnit.SECONDS);
            if (o instanceof RegisterResult) {
                success++;
            } else if (o instanceof BizException be && be.getErrorCode() == ErrorCode.SOLD_OUT) {
                soldOut++;
            }
        }
        pool.shutdownNow();

        assertEquals(quota, success, "成功报名人数必须等于名额上限");
        assertEquals(threads - quota, soldOut, "其余请求应收到名额已满");
        assertEquals(0, remaining(6L), "剩余名额不能为负");
        assertEquals(quota, count("SELECT COUNT(*) FROM registrations WHERE ticket_type_id = 6 AND status = 'CONFIRMED'"));
        assertEquals(quota, count("SELECT COUNT(*) FROM tickets WHERE ticket_type_id = 6 AND status = 'VALID'"));
        assertEquals(quota, count("SELECT COUNT(DISTINCT user_id) FROM tickets WHERE ticket_type_id = 6"));
    }

    @Test
    void concurrentSameIdempotencyKey_createsSingleRegistration() throws Exception {
        int threads = 8;
        String key = "conc-idem-key";
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                gate.await(10, TimeUnit.SECONDS);
                try {
                    RegisterResult r = registrationService.register(7L, new RegisterRequest(1L, 1L, key));
                    System.out.printf("[幂等重放] %s userId=7 key=%s registrationId=%d%n",
                            Thread.currentThread().getName(), key, r.registrationId());
                    return r;
                } catch (BizException e) {
                    System.out.printf("[幂等重放失败] %s userId=7 key=%s code=%s msg=%s%n",
                            Thread.currentThread().getName(), key, e.getErrorCode(), e.getMessage());
                    return e;
                }
            }));
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        gate.countDown();
        Long registrationId = null;
        for (Future<Object> f : futures) {
            Object o = f.get(60, TimeUnit.SECONDS);
            if (o instanceof RegisterResult r) {
                if (registrationId == null) {
                    registrationId = r.registrationId();
                } else {
                    assertEquals(registrationId, r.registrationId(), "幂等键并发提交必须返回同一报名");
                }
            } else {
                throw new AssertionError("幂等重放不应抛出业务异常: " + o);
            }
        }
        pool.shutdownNow();

        assertNotNull(registrationId);
        assertEquals(1, count("SELECT COUNT(*) FROM registrations WHERE idempotency_key = ?", key));
        assertEquals(1, count("SELECT COUNT(*) FROM tickets WHERE user_id = 7 AND session_id = 1"));
        assertEquals(98, remaining(1L), "幂等并发只允许扣减一次名额");
    }

    @Test
    void concurrentDifferentKeysForSameUser_onlyOneRegistrationSucceeds() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final String key = "conc-dup-" + i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                gate.await(10, TimeUnit.SECONDS);
                try {
                    RegisterResult r = registrationService.register(8L, new RegisterRequest(1L, 1L, key));
                    System.out.printf("[同用户重复报名成功] %s userId=8 key=%s registrationId=%d%n",
                            Thread.currentThread().getName(), key, r.registrationId());
                    return r;
                } catch (BizException e) {
                    System.out.printf("[同用户重复报名被拒] %s userId=8 key=%s code=%s msg=%s%n",
                            Thread.currentThread().getName(), key, e.getErrorCode(), e.getMessage());
                    return e;
                }
            }));
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        gate.countDown();
        int success = 0;
        int duplicate = 0;
        for (Future<Object> f : futures) {
            Object o = f.get(60, TimeUnit.SECONDS);
            if (o instanceof RegisterResult) {
                success++;
            } else if (o instanceof BizException be) {
                if (be.getErrorCode() == ErrorCode.DUPLICATE_REGISTRATION) {
                    duplicate++;
                } else if (be.getErrorCode() == ErrorCode.CONFLICT) {
                    // 极端情况下锁等待超时也视为被拒绝
                    duplicate++;
                } else {
                    throw new AssertionError("非预期业务异常: " + be.getErrorCode());
                }
            }
        }
        pool.shutdownNow();
        assertEquals(1, success, "同一用户同一场次只能成功报名一次");
        assertEquals(threads - 1, duplicate);
        assertEquals(98, remaining(1L));
        assertEquals(1, count("SELECT COUNT(*) FROM registrations WHERE user_id = 8 AND session_id = 1"));
    }

    // ------------------------------------------------------------------ 工具

    private int remaining(Long ticketTypeId) {
        Integer v = jdbc.queryForObject("SELECT remaining_quota FROM ticket_types WHERE id = ?", Integer.class, ticketTypeId);
        return v == null ? -1 : v;
    }

    private int count(String sql, Object... args) {
        Integer v = jdbc.queryForObject(sql, Integer.class, args);
        return v == null ? 0 : v;
    }

    private String regStatus(Long registrationId) {
        return jdbc.queryForObject("SELECT status FROM registrations WHERE id = ?", String.class, registrationId);
    }
}
