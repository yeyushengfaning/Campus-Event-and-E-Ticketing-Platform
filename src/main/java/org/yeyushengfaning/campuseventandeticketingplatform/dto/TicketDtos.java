package org.yeyushengfaning.campuseventandeticketingplatform.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 报名、支付、取消、退票、候补与核验相关的请求与视图 DTO。
 */
public final class TicketDtos {

    private TicketDtos() {
    }

    /**
     * 免费票报名 / 付费票下单请求。
     *
     * @param sessionId      场次 ID，必填
     * @param ticketTypeId   票种 ID，必填
     * @param idempotencyKey 报名幂等键，最长 100 位；同一键重复提交返回首次报名结果，为空时由服务端生成
     */
    public record RegisterRequest(
            @NotNull(message = "场次不能为空") Long sessionId,
            @NotNull(message = "票种不能为空") Long ticketTypeId,
            @Size(max = 100, message = "幂等键最长 100 位") String idempotencyKey) {
    }

    /**
     * 报名 / 下单结果视图。
     *
     * @param registrationId 报名 ID
     * @param registrationNo 报名编号
     * @param status         报名状态：CONFIRMED 已确认（免费票出票）/ PENDING_PAYMENT 待支付（付费票锁定名额）
     * @param ticketNo       电子票号，免费票出票后有值，付费票待支付时为 null
     * @param orderNo        订单号，付费票有值，免费票为 null
     * @param orderStatus    订单状态，付费票为 PENDING_PAYMENT，免费票为 null
     * @param orderAmount    订单金额，付费票有值，免费票为 null
     * @param orderExpireAt  订单支付截止时间，付费票有值，免费票为 null
     * @param qrContent      电子票二维码内容，免费票出票后有值
     * @param qrImageBase64  电子票二维码图片 Base64，免费票出票后有值
     * @param message        结果提示文案
     */
    public record RegisterResult(
            Long registrationId,
            String registrationNo,
            String status,
            String ticketNo,
            String orderNo,
            String orderStatus,
            BigDecimal orderAmount,
            LocalDateTime orderExpireAt,
            String qrContent,
            String qrImageBase64,
            String message) {
    }

    /**
     * 模拟支付请求。
     *
     * @param idempotencyKey 支付幂等键，最长 100 位；同一键重复支付返回首次结果，为空时由服务端生成
     */
    public record PayRequest(@Size(max = 100, message = "幂等键最长 100 位") String idempotencyKey) {
    }

    /**
     * 模拟支付结果视图。
     *
     * @param orderNo       订单号
     * @param status        订单状态：PAID 已支付
     * @param paymentNo     支付流水号
     * @param ticketNo      生成的电子票号
     * @param qrContent     电子票二维码内容
     * @param qrImageBase64 电子票二维码图片 Base64
     * @param message       结果提示文案
     */
    public record PayResult(
            String orderNo,
            String status,
            String paymentNo,
            String ticketNo,
            String qrContent,
            String qrImageBase64,
            String message) {
    }

    /**
     * 取消报名请求。
     *
     * @param reason 取消原因，可选，最长 255 位
     */
    public record CancelRequest(@Size(max = 255, message = "原因最长 255 位") String reason) {
    }

    /**
     * 退票请求。
     *
     * @param reason 退票原因，可选，最长 255 位
     */
    public record RefundRequest(@Size(max = 255, message = "原因最长 255 位") String reason) {
    }

    /**
     * 加入候补请求（票种已满额时使用）。
     *
     * @param sessionId    场次 ID，必填
     * @param ticketTypeId 票种 ID，必填
     */
    public record WaitlistRequest(
            @NotNull(message = "场次不能为空") Long sessionId,
            @NotNull(message = "票种不能为空") Long ticketTypeId) {
    }

    /**
     * 加入候补结果视图。
     *
     * @param waitlistId     候补记录 ID
     * @param registrationId 对应的候补报名记录 ID
     * @param ticketTypeId   票种 ID
     * @param position       当前排队位置，从 1 开始（按候补记录 id 升序）
     * @param status         候补状态：WAITING 排队中 / NOTIFIED 已通知名额释放
     * @param message        结果提示文案
     */
    public record WaitlistResult(
            Long waitlistId,
            Long registrationId,
            Long ticketTypeId,
            long position,
            String status,
            String message) {
    }

    /**
     * 「我的报名」列表项视图，聚合报名、活动、场次、票种、订单、电子票与候补信息。
     *
     * @param id             报名 ID
     * @param registrationNo 报名编号
     * @param eventId        活动 ID
     * @param eventTitle     活动标题
     * @param eventCategory  活动分类
     * @param eventCoverUrl  活动封面地址
     * @param sessionId      场次 ID
     * @param venueName      场地名称
     * @param venueLocation  场地位置
     * @param startTime      场次开始时间
     * @param endTime        场次结束时间
     * @param ticketTypeId   票种 ID
     * @param ticketTypeName 票种名称
     * @param kind           票种类型：FREE 免费票 / PAID 付费票
     * @param price          票价
     * @param status         报名状态：PENDING_PAYMENT 待支付 / CONFIRMED 已确认 / CANCELLED 已取消 / WAITLISTED 候补中 / EXPIRED 已过期 / REFUNDED 已退票
     * @param orderNo        订单号，有订单时有值
     * @param orderStatus    订单状态：PENDING_PAYMENT / PAID / CANCELLED / REFUNDED
     * @param orderAmount    订单金额
     * @param orderExpireAt  订单支付截止时间
     * @param ticketId       电子票 ID，已出票时有值
     * @param ticketNo       电子票号，已出票时有值
     * @param ticketStatus   电子票状态：VALID 有效 / USED 已核验 / VOID 已作废
     * @param checkedInAt    核验入场时间，未核验时为 null
     * @param qrContent      电子票二维码内容，仅有效且可展示时返回
     * @param qrImageBase64  电子票二维码图片 Base64
     * @param waitlistId     候补记录 ID，候补中的报名有值
     * @param cancellable    当前用户此刻是否可取消该报名
     * @param refundable     当前用户此刻是否可申请退票
     * @param createdAt      报名创建时间
     */
    public record RegistrationView(
            Long id,
            String registrationNo,
            Long eventId,
            String eventTitle,
            String eventCategory,
            String eventCoverUrl,
            Long sessionId,
            String venueName,
            String venueLocation,
            LocalDateTime startTime,
            LocalDateTime endTime,
            Long ticketTypeId,
            String ticketTypeName,
            String kind,
            BigDecimal price,
            String status,
            String orderNo,
            String orderStatus,
            BigDecimal orderAmount,
            LocalDateTime orderExpireAt,
            Long ticketId,
            String ticketNo,
            String ticketStatus,
            LocalDateTime checkedInAt,
            String qrContent,
            String qrImageBase64,
            Long waitlistId,
            boolean cancellable,
            boolean refundable,
            LocalDateTime createdAt) {
    }

    /**
     * 现场核验请求；二维码内容与手动票号至少填一项，同时提供时优先解析二维码。
     *
     * @param sessionId  核验的场次 ID，必填；核验员必须已被分配到该场次
     * @param qrContent  扫码得到的二维码内容，最长 2000 位
     * @param ticketNo   手动输入的票号兜底，最长 40 位
     * @param deviceInfo 核验设备信息，最长 255 位
     */
    public record CheckinRequest(
            @NotNull(message = "场次不能为空") Long sessionId,
            @Size(max = 2000, message = "二维码内容过长") String qrContent,
            @Size(max = 40, message = "票号最长 40 位") String ticketNo,
            @Size(max = 255, message = "设备信息最长 255 位") String deviceInfo) {
    }

    /**
     * 核验成功结果视图；重复核验、无效票、非本场次等异常通过业务错误码与其 data 返回。
     *
     * @param result            核验结果码，成功时为 SUCCESS（异常场景 data 中还会出现 ALREADY_CHECKED_IN 重复核验 / VOID 已作废 / WRONG_SESSION 非本场次）
     * @param message           结果提示文案
     * @param ticketNo          票号
     * @param ticketId          电子票 ID
     * @param eventId           活动 ID
     * @param eventTitle        活动标题
     * @param sessionId         场次 ID
     * @param venueId           场地 ID
     * @param venueName         场地名称
     * @param sessionStartTime  场次开始时间
     * @param ticketTypeName    票种名称
     * @param participantName   持票人姓名（脱敏）
     * @param orderId           关联订单 ID，免费票为 null
     * @param paidAmount        实付金额，免费票为 0 或 null
     * @param checkedInAt       本次核验时间
     * @param firstCheckedInAt  首次核验时间（仅在重复核验异常场景的 data 中返回）
     */
    public record CheckinResult(
            String result,
            String message,
            String ticketNo,
            Long ticketId,
            Long eventId,
            String eventTitle,
            Long sessionId,
            Long venueId,
            String venueName,
            LocalDateTime sessionStartTime,
            String ticketTypeName,
            String participantName,
            Long orderId,
            BigDecimal paidAmount,
            LocalDateTime checkedInAt,
            LocalDateTime firstCheckedInAt) {
    }

    /**
     * 核验员可见的场次视图（仅包含被分配给当前核验员的场次）。
     *
     * @param assignmentId   分配记录 ID
     * @param sessionId      场次 ID
     * @param eventId        活动 ID
     * @param eventTitle     活动标题
     * @param eventCategory  活动分类
     * @param venueId        场地 ID
     * @param venueName      场地名称
     * @param venueLocation  场地位置
     * @param startTime      场次开始时间
     * @param endTime        场次结束时间
     * @param confirmedCount 已确认报名数（核验进度分母）
     * @param checkedInCount 已核验数（核验进度分子）
     */
    public record VerifierSessionView(
            Long assignmentId,
            Long sessionId,
            Long eventId,
            String eventTitle,
            String eventCategory,
            Long venueId,
            String venueName,
            String venueLocation,
            LocalDateTime startTime,
            LocalDateTime endTime,
            long confirmedCount,
            long checkedInCount) {
    }

    /**
     * 通用操作结果视图（如取消候补等无需返回实体数据的操作）。
     *
     * @param status  操作后的状态
     * @param message 结果提示文案
     */
    public record OperationResult(String status, String message) {
    }

    /**
     * 退票结果视图。
     *
     * @param refundNo 退款流水号
     * @param orderNo  原订单号
     * @param amount   退款金额
     * @param status   退款状态：SUCCESS 成功
     * @param message  结果提示文案
     */
    public record RefundResult(
            String refundNo,
            String orderNo,
            BigDecimal amount,
            String status,
            String message) {
    }
}
