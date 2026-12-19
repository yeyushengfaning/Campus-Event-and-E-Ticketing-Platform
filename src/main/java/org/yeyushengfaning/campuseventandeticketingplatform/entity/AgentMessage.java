package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 会话消息实体，对应 {@code agent_messages} 表。
 * 保存用户与助手在会话中的文本消息，供模型上下文与历史记录查询使用。
 */
@Data
@TableName("agent_messages")
public class AgentMessage {
    /** 消息主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 所属会话 ID（对应 agent_conversations.id） */
    private Long conversationId;
    /** 消息角色：user 用户 / assistant 助手 */
    private String role;
    /** 消息文本内容 */
    private String content;
    /** 消息创建时间 */
    private LocalDateTime createdAt;
}
