package org.yeyushengfaning.campuseventandeticketingplatform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 智能体对话、会话、待确认操作与工具日志相关的请求与视图 DTO。
 */
public final class AgentDtos {

    private AgentDtos() {
    }

    /**
     * 发起 AI 对话请求。
     *
     * @param conversationId 会话 ID；为空表示新建会话
     * @param message        用户消息内容，1-2000 位
     */
    public record ChatRequest(
            Long conversationId,
            @NotBlank(message = "消息内容不能为空") @Size(max = 2000, message = "消息最长 2000 位") String message) {
    }

    /**
     * AI 会话列表项视图。
     *
     * @param id        会话 ID
     * @param title     会话标题
     * @param createdAt 创建时间
     * @param updatedAt 最近更新时间
     */
    public record ConversationView(
            Long id,
            String title,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    /**
     * AI 会话消息视图。
     *
     * @param id        消息 ID
     * @param role      消息角色：user 用户 / assistant 助手
     * @param content   消息内容
     * @param createdAt 消息时间
     */
    public record MessageView(
            Long id,
            String role,
            String content,
            LocalDateTime createdAt) {
    }

    /**
     * AI 待确认报名操作视图，供前端展示确认卡片。
     *
     * @param id             待确认操作 ID
     * @param conversationId 所属会话 ID
     * @param eventId        活动 ID
     * @param eventTitle     活动标题
     * @param sessionId      场次 ID
     * @param venueName      场地名称
     * @param startTime      场次开始时间
     * @param endTime        场次结束时间
     * @param ticketTypeId   票种 ID
     * @param ticketTypeName 票种名称
     * @param kind           票种类型：FREE 免费票 / PAID 付费票
     * @param price          票价
     * @param remainingQuota 当前剩余名额
     * @param summary        摘要文本（由操作保存的 summaryJson 提供）
     * @param status         状态：PENDING 待确认 / CONFIRMED 已确认 / CANCELLED 已取消 / EXPIRED 已过期
     * @param expiresAt      确认截止时间
     */
    public record PendingActionView(
            Long id,
            Long conversationId,
            Long eventId,
            String eventTitle,
            Long sessionId,
            String venueName,
            LocalDateTime startTime,
            LocalDateTime endTime,
            Long ticketTypeId,
            String ticketTypeName,
            String kind,
            BigDecimal price,
            Integer remainingQuota,
            String summary,
            String status,
            LocalDateTime expiresAt) {
    }

    /**
     * AI 工具调用日志视图，仅日志归属用户本人可见。
     *
     * @param id               日志 ID
     * @param conversationId   所属会话 ID，可为空
     * @param toolName         工具名称
     * @param argumentsSummary 参数摘要（已脱敏并截断）
     * @param resultSummary    结果摘要（已脱敏并截断）
     * @param success          是否执行成功
     * @param durationMs       执行耗时（毫秒）
     * @param createdAt        记录时间
     */
    public record ToolLogView(
            Long id,
            Long conversationId,
            String toolName,
            String argumentsSummary,
            String resultSummary,
            boolean success,
            long durationMs,
            LocalDateTime createdAt) {
    }

    /**
     * 用户确认 AI 待确认报名操作后的结果。
     *
     * @param pendingActionId    待确认操作 ID
     * @param status             待确认操作最新状态：CONFIRMED 已执行
     * @param registrationId     生成的报名 ID
     * @param registrationNo     报名编号
     * @param registrationStatus 报名状态：CONFIRMED 已确认（免费票）/ PENDING_PAYMENT 待支付（付费票）
     * @param ticketNo           票号，免费票出票后有值，付费票待支付时为 null
     * @param orderNo            订单号，付费票有值，免费票为 null
     * @param orderStatus        订单状态，付费票为 PENDING_PAYMENT，免费票为 null
     * @param orderAmount        订单金额，免费票为 null
     * @param orderExpireAt      订单支付截止时间，免费票为 null
     * @param qrContent          电子票二维码内容，免费票出票后有值
     * @param qrImageBase64      电子票二维码图片 Base64，免费票出票后有值
     * @param message            结果提示文案
     */
    public record ConfirmResult(
            Long pendingActionId,
            String status,
            Long registrationId,
            String registrationNo,
            String registrationStatus,
            String ticketNo,
            String orderNo,
            String orderStatus,
            BigDecimal orderAmount,
            LocalDateTime orderExpireAt,
            String qrContent,
            String qrImageBase64,
            String message) {
    }
}
