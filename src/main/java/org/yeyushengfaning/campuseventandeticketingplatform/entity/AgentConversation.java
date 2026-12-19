package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 会话实体，对应 {@code agent_conversations} 表。
 * 每个用户可拥有多个会话，会话与消息、待确认操作、工具日志均按归属用户隔离。
 */
@Data
@TableName("agent_conversations")
public class AgentConversation {
    /** 会话主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 会话所属用户 ID（对应 users.id，仅本人可见与操作） */
    private Long userId;
    /** 会话标题（通常取自首条用户消息摘要） */
    private String title;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间（有新消息时刷新，用于会话列表排序） */
    private LocalDateTime updatedAt;
}
