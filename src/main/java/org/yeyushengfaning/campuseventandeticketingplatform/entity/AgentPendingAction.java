package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 待确认报名操作实体，对应 {@code agent_pending_actions} 表。
 * 模型调用报名工具时只生成待确认操作，用户显式确认后才执行真实报名或下单。
 */
@Data
@TableName("agent_pending_actions")
public class AgentPendingAction {
    /** 待确认操作主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 所属会话 ID（对应 agent_conversations.id） */
    private Long conversationId;
    /** 发起操作的用户 ID（对应 users.id，确认与取消须校验归属） */
    private Long userId;
    /** 待报名的活动 ID（对应 events.id） */
    private Long eventId;
    /** 待报名的场次 ID（对应 event_sessions.id） */
    private Long sessionId;
    /** 待报名的票种 ID（对应 ticket_types.id） */
    private Long ticketTypeId;
    /** 报名摘要 JSON（活动、场次、票种、价格、余量、截止时间等，供前端卡片展示） */
    private String summaryJson;
    /** 状态：PENDING 待确认 / CONFIRMED 已确认并执行 / CANCELLED 已取消 / EXPIRED 已过期 */
    private String status;
    /** 确认成功后关联的报名 ID（对应 registrations.id） */
    private Long registrationId;
    /** 操作过期时间（超过后确认返回 1018） */
    private LocalDateTime expiresAt;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
