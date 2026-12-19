package org.yeyushengfaning.campuseventandeticketingplatform.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 活动、场次、票种、场地与统计相关的请求与视图 DTO。
 */
public final class EventDtos {

    private EventDtos() {
    }

    /**
     * 新建 / 编辑活动请求。
     *
     * @param title       活动标题，必填，最长 150 位
     * @param category    活动分类，必填，最长 50 位，可自定义新分类
     * @param tags        活动标签，英文逗号分隔，最长 255 位
     * @param location    活动地点说明文本，最长 200 位
     * @param coverUrl    封面图片访问地址，最长 255 位
     * @param description 活动介绍，最长 5000 位
     * @param notice      参与须知，最长 5000 位
     */
    public record EventSaveRequest(
            @NotBlank(message = "活动标题不能为空") @Size(max = 150, message = "活动标题最长 150 位") String title,
            @NotBlank(message = "活动分类不能为空") @Size(max = 50, message = "活动分类最长 50 位") String category,
            @Size(max = 255, message = "标签最长 255 位") String tags,
            @Size(max = 200, message = "地点最长 200 位") String location,
            @Size(max = 255, message = "封面地址过长") String coverUrl,
            @Size(max = 5000, message = "活动介绍最长 5000 位") String description,
            @Size(max = 5000, message = "参与须知最长 5000 位") String notice) {
    }

    /**
     * 新建 / 编辑场次请求。
     *
     * @param venueId              举办场地 ID，必填
     * @param startTime            场次开始时间，必填
     * @param endTime              场次结束时间，必填且须晚于开始时间
     * @param registrationDeadline 报名截止时间，必填且须早于开始时间
     */
    public record SessionSaveRequest(
            @NotNull(message = "场地不能为空") Long venueId,
            @NotNull(message = "开始时间不能为空") LocalDateTime startTime,
            @NotNull(message = "结束时间不能为空") LocalDateTime endTime,
            @NotNull(message = "报名截止时间不能为空") LocalDateTime registrationDeadline) {
    }

    /**
     * 新建票种请求。
     *
     * @param name        票种名称，必填，最长 100 位
     * @param kind        票种类型，必填：FREE 免费票 / PAID 付费票
     * @param price       票价，必填；免费票必须为 0，付费票必须大于 0
     * @param totalQuota  总名额，必填，至少为 1；初始剩余名额等于总名额
     * @param maxPerUser  每人限购数，必填，至少为 1 且不能大于总名额
     */
    public record TicketTypeSaveRequest(
            @NotBlank(message = "票种名称不能为空") @Size(max = 100, message = "票种名称最长 100 位") String name,
            @NotBlank(message = "票种类型不能为空") String kind,
            @NotNull(message = "票价不能为空") @DecimalMin(value = "0", message = "票价不能为负数") BigDecimal price,
            @NotNull(message = "总名额不能为空") @Min(value = 1, message = "总名额至少为 1") Integer totalQuota,
            @NotNull(message = "每人限购数不能为空") @Min(value = 1, message = "每人限购数至少为 1") Integer maxPerUser) {
    }

    /**
     * 编辑票种请求；字段为 null（名称同时允许空白）表示不修改该项。
     *
     * @param name       新票种名称，null 或空白表示不修改
     * @param price      新票价，null 表示不修改；免费票必须为 0，付费票必须大于 0
     * @param totalQuota 新总名额，null 表示不修改；不能小于已占用名额（已报名 + 待支付），变更会写入名额审计
     * @param maxPerUser 新每人限购数，null 表示不修改；不能大于有效总名额
     */
    public record TicketTypeUpdateRequest(
            @Size(max = 100, message = "票种名称最长 100 位") String name,
            @DecimalMin(value = "0", message = "票价不能为负数") BigDecimal price,
            @Min(value = 1, message = "总名额至少为 1") Integer totalQuota,
            @Min(value = 1, message = "每人限购数至少为 1") Integer maxPerUser) {
    }

    /**
     * 组织者向已确认报名用户发送活动变更通知的请求。
     *
     * @param title   通知标题，必填，最长 150 位
     * @param content 通知内容，必填，最长 1000 位
     */
    public record NotifyRequest(
            @NotBlank(message = "通知标题不能为空") @Size(max = 150, message = "通知标题最长 150 位") String title,
            @NotBlank(message = "通知内容不能为空") @Size(max = 1000, message = "通知内容最长 1000 位") String content) {
    }

    /**
     * 新建 / 编辑场地请求。
     *
     * @param name     场地名称，必填，最长 100 位，全局唯一
     * @param location 场地位置，最长 200 位
     * @param capacity 场地容量（人数上限），必填，至少为 1
     * @param status   场地状态：ACTIVE 启用 / DISABLED 停用；新建时为空默认 ACTIVE
     */
    public record VenueSaveRequest(
            @NotBlank(message = "场地名称不能为空") @Size(max = 100, message = "场地名称最长 100 位") String name,
            @Size(max = 200, message = "场地位置最长 200 位") String location,
            @NotNull(message = "容量不能为空") @Min(value = 1, message = "容量至少为 1") Integer capacity,
            @Size(max = 20) String status) {
    }

    /**
     * 场地视图。
     *
     * @param id       场地 ID
     * @param name     场地名称
     * @param location 场地位置
     * @param capacity 场地容量（人数上限）
     * @param status   场地状态：ACTIVE 启用 / DISABLED 停用
     */
    public record VenueView(Long id, String name, String location, Integer capacity, String status) {
    }

    /**
     * 票种视图。
     *
     * @param id             票种 ID
     * @param sessionId      所属场次 ID
     * @param name           票种名称
     * @param kind           票种类型：FREE 免费票 / PAID 付费票
     * @param price          票价
     * @param totalQuota     总名额
     * @param remainingQuota 剩余名额
     * @param maxPerUser     每人限购数
     * @param status         票种状态：ACTIVE 正常可售；非 ACTIVE 视为停用
     */
    public record TicketTypeView(
            Long id,
            Long sessionId,
            String name,
            String kind,
            BigDecimal price,
            Integer totalQuota,
            Integer remainingQuota,
            Integer maxPerUser,
            String status) {
    }

    /**
     * 场次视图，包含场地信息与该场次下的全部票种。
     *
     * @param id                   场次 ID
     * @param eventId              所属活动 ID
     * @param venueId              举办场地 ID
     * @param venueName            场地名称
     * @param venueLocation        场地位置
     * @param venueCapacity        场地容量
     * @param startTime            开始时间
     * @param endTime              结束时间
     * @param registrationDeadline 报名截止时间
     * @param status               场次状态：ACTIVE 正常开放；非 ACTIVE 视为停用
     * @param ticketTypes          该场次下的票种列表
     */
    public record SessionView(
            Long id,
            Long eventId,
            Long venueId,
            String venueName,
            String venueLocation,
            Integer venueCapacity,
            LocalDateTime startTime,
            LocalDateTime endTime,
            LocalDateTime registrationDeadline,
            String status,
            List<TicketTypeView> ticketTypes) {
    }

    /**
     * 活动列表项视图（公开检索、组织者活动列表与管理后台列表共用）。
     *
     * @param id             活动 ID
     * @param title          活动标题
     * @param category       活动分类
     * @param tags           活动标签（英文逗号分隔）
     * @param location       活动地点说明文本
     * @param organizerId    主办组织者用户 ID
     * @param organizerName  主办组织者昵称
     * @param organizerOrgName 主办组织 / 社团名称
     * @param coverUrl       封面图片地址
     * @param description    活动介绍
     * @param status         活动状态：PENDING_REVIEW 待审核 / PUBLISHED 已发布 / REJECTED 已驳回 / OFFLINE 已下架 / FINISHED 已结束
     * @param rejectReason   驳回原因，仅 REJECTED 时有值
     * @param earliestStart  所有场次中最早的开始时间，无场次时为 null
     * @param latestEnd      所有场次中最晚的结束时间，无场次时为 null
     * @param minPrice       所有票种中的最低票价
     * @param totalQuota     所有票种总名额之和
     * @param remainingQuota 所有票种剩余名额之和
     * @param sessionCount   场次数量
     * @param createdAt      活动创建时间
     */
    public record EventListItem(
            Long id,
            String title,
            String category,
            String tags,
            String location,
            Long organizerId,
            String organizerName,
            String organizerOrgName,
            String coverUrl,
            String description,
            String status,
            String rejectReason,
            LocalDateTime earliestStart,
            LocalDateTime latestEnd,
            BigDecimal minPrice,
            int totalQuota,
            int remainingQuota,
            int sessionCount,
            LocalDateTime createdAt) {
    }

    /**
     * 活动详情视图（公开详情接口与组织者 / 管理员详情接口共用，也是读缓存缓存的对象）。
     *
     * @param id              活动 ID
     * @param title           活动标题
     * @param category        活动分类
     * @param tags            活动标签（英文逗号分隔）
     * @param location        活动地点说明文本
     * @param organizerId     主办组织者用户 ID
     * @param organizerName   主办组织者昵称
     * @param organizerOrgName 主办组织 / 社团名称
     * @param organizerContact 主办组织者联系方式
     * @param coverUrl        封面图片地址
     * @param description     活动介绍
     * @param notice          参与须知
     * @param status          活动状态：PENDING_REVIEW 待审核 / PUBLISHED 已发布 / REJECTED 已驳回 / OFFLINE 已下架 / FINISHED 已结束
     * @param rejectReason    驳回原因，仅 REJECTED 时有值
     * @param createdAt       活动创建时间
     * @param updatedAt       活动最近更新时间
     * @param sessions        活动下的全部场次（含各场次票种与余量）
     */
    public record EventDetailView(
            Long id,
            String title,
            String category,
            String tags,
            String location,
            Long organizerId,
            String organizerName,
            String organizerOrgName,
            String organizerContact,
            String coverUrl,
            String description,
            String notice,
            String status,
            String rejectReason,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<SessionView> sessions) {
    }

    /**
     * 按场次维度的活动统计视图。
     *
     * @param sessionId      场次 ID
     * @param venueId        场地 ID
     * @param venueName      场地名称
     * @param startTime      场次开始时间
     * @param endTime        场次结束时间
     * @param confirmedCount 该场次已确认报名数
     * @param checkedInCount 该场次已核验数
     */
    public record SessionStatsView(
            Long sessionId,
            Long venueId,
            String venueName,
            LocalDateTime startTime,
            LocalDateTime endTime,
            long confirmedCount,
            long checkedInCount) {
    }

    /**
     * 按票种维度的活动统计视图。
     *
     * @param ticketTypeId   票种 ID
     * @param ticketTypeName 票种名称
     * @param kind           票种类型：FREE 免费票 / PAID 付费票
     * @param confirmedCount 该票种已确认报名数
     * @param totalQuota     总名额
     * @param remainingQuota 剩余名额
     */
    public record TicketTypeStatView(
            Long ticketTypeId,
            String ticketTypeName,
            String kind,
            long confirmedCount,
            int totalQuota,
            int remainingQuota) {
    }

    /**
     * 活动整体统计视图。
     *
     * @param eventId        活动 ID
     * @param title          活动标题
     * @param status         活动状态：PENDING_REVIEW / PUBLISHED / REJECTED / OFFLINE / FINISHED
     * @param confirmedCount 已确认报名总数
     * @param checkedInCount 已核验总数
     * @param attendanceRate 到场率（已核验数 / 已确认数，无确认报名时为 0）
     * @param waitlistCount  候补人数
     * @param totalQuota     所有票种总名额之和
     * @param remainingQuota 所有票种剩余名额之和
     * @param sessions       按场次统计列表
     * @param ticketTypes    按票种统计列表
     */
    public record EventStatsView(
            Long eventId,
            String title,
            String status,
            long confirmedCount,
            long checkedInCount,
            double attendanceRate,
            long waitlistCount,
            int totalQuota,
            int remainingQuota,
            List<SessionStatsView> sessions,
            List<TicketTypeStatView> ticketTypes) {
    }

    /**
     * 某场次某票种的实时可报名状态视图（AI 工具与余量查询使用）。
     *
     * @param eventId              活动 ID
     * @param eventTitle           活动标题
     * @param sessionId            场次 ID
     * @param venueName            场地名称
     * @param startTime            场次开始时间
     * @param endTime              场次结束时间
     * @param registrationDeadline 报名截止时间
     * @param ticketTypeId         票种 ID
     * @param ticketTypeName       票种名称
     * @param kind                 票种类型：FREE 免费票 / PAID 付费票
     * @param price                票价
     * @param totalQuota           总名额
     * @param remainingQuota       剩余名额
     * @param maxPerUser           每人限购数
     * @param registrationOpen     当前是否开放报名（活动已发布、场次有效且未过报名截止）
     * @param soldOut              是否已售罄（剩余名额为 0）
     * @param canWaitlist          是否可加入候补（已售罄且开放报名）
     */
    public record TicketAvailability(
            Long eventId,
            String eventTitle,
            Long sessionId,
            String venueName,
            LocalDateTime startTime,
            LocalDateTime endTime,
            LocalDateTime registrationDeadline,
            Long ticketTypeId,
            String ticketTypeName,
            String kind,
            BigDecimal price,
            Integer totalQuota,
            Integer remainingQuota,
            Integer maxPerUser,
            boolean registrationOpen,
            boolean soldOut,
            boolean canWaitlist) {
    }

    /**
     * 组织者查看的报名名单项视图，姓名、学号、手机号已脱敏。
     *
     * @param id               报名 ID
     * @param registrationNo   报名编号
     * @param eventId          活动 ID
     * @param sessionId        场次 ID
     * @param sessionStartTime 场次开始时间
     * @param sessionEndTime   场次结束时间
     * @param venueName        场地名称
     * @param ticketTypeId     票种 ID
     * @param ticketTypeName   票种名称
     * @param userId           报名用户 ID
     * @param nickname         参与者昵称
     * @param studentNoMasked  脱敏后的学号
     * @param phoneMasked      脱敏后的手机号
     * @param status           报名状态：PENDING_PAYMENT 待支付 / CONFIRMED 已确认 / CANCELLED 已取消 / WAITLISTED 候补中 / EXPIRED 已过期 / REFUNDED 已退票
     * @param ticketNo         电子票号，未出票时为 null
     * @param ticketStatus     电子票状态：VALID 有效 / USED 已核验 / VOID 已作废
     * @param checkedInAt      核验入场时间，未核验时为 null
     * @param orderNo          订单号，免费票或未下单时为 null
     * @param orderStatus      订单状态：PENDING_PAYMENT / PAID / CANCELLED / REFUNDED
     * @param orderAmount      订单金额
     * @param createdAt        报名创建时间
     */
    public record OrganizerRegistrationView(
            Long id,
            String registrationNo,
            Long eventId,
            Long sessionId,
            LocalDateTime sessionStartTime,
            LocalDateTime sessionEndTime,
            String venueName,
            Long ticketTypeId,
            String ticketTypeName,
            Long userId,
            String nickname,
            String studentNoMasked,
            String phoneMasked,
            String status,
            String ticketNo,
            String ticketStatus,
            LocalDateTime checkedInAt,
            String orderNo,
            String orderStatus,
            BigDecimal orderAmount,
            LocalDateTime createdAt) {
    }
}
