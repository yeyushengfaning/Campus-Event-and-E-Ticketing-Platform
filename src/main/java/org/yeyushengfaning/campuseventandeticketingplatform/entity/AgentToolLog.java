package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 工具调用日志实体，对应 {@code agent_tool_logs} 表。
 * 记录模型调用受控工具的工具名、脱敏后的参数 / 结果摘要、耗时与成功状态。
 */
@Data
@TableName("agent_tool_logs")
public class AgentToolLog {
    /** 日志主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 关联会话 ID（对应 agent_conversations.id，可为空） */
    private Long conversationId;
    /** 调用所属用户 ID（对应 users.id，日志仅本人可见） */
    private Long userId;
    /** 被调用的工具名称 */
    private String toolName;
    /** 参数摘要（手机号等敏感信息已脱敏，超长内容被截断） */
    private String argumentsSummary;
    /** 结果摘要（手机号等敏感信息已脱敏，超长内容被截断） */
    private String resultSummary;
    /** 是否执行成功：1 成功 / 0 失败 */
    private Integer success;
    /** 工具执行耗时（毫秒） */
    private Long durationMs;
    /** 日志记录时间 */
    private LocalDateTime createdAt;
}
