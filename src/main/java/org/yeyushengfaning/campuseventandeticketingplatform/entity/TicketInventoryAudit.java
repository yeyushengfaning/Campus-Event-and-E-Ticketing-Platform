package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 票种名额审计实体，对应 {@code ticket_inventory_audits} 表。
 * 组织者或管理员每次调整票种总名额时写入一条记录，便于追溯变更前后数值与原因。
 */
@Data
@TableName("ticket_inventory_audits")
public class TicketInventoryAudit {
    /** 审计记录主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 被调整的票种 ID（对应 ticket_types.id） */
    private Long ticketTypeId;
    /** 调整前的总名额 */
    private Integer oldTotalQuota;
    /** 调整后的总名额 */
    private Integer newTotalQuota;
    /** 调整原因 */
    private String reason;
    /** 操作人用户 ID（组织者或管理员，对应 users.id） */
    private Long operatorId;
    /** 调整发生时间 */
    private LocalDateTime createdAt;
}
