package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 票种实体，对应 {@code ticket_types} 表。
 * 每个票种挂在某个场次下，定义票价、总名额、剩余名额、每人限购与启停状态。
 */
@Data
@TableName("ticket_types")
public class TicketType {
    /** 票种主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 所属场次 ID（对应 event_sessions.id） */
    private Long sessionId;
    /** 票种名称（如「普通票」「VIP 票」） */
    private String name;
    /** 票种类型：FREE 免费票 / PAID 付费票 */
    private String kind;
    /** 票价（免费票为 0） */
    private BigDecimal price;
    /** 总名额（组织者可调整，调整时写入名额审计） */
    private Integer totalQuota;
    /** 剩余名额（由数据库条件更新原子扣减 / 回补，不允许为负） */
    private Integer remainingQuota;
    /** 每个用户在该票种下允许的最大有效报名数 */
    private Integer maxPerUser;
    /** 票种状态：ACTIVE 正常可售；非 ACTIVE 视为停用，不可报名 */
    private String status;
    /** 变更版本号：扣减与回补不依赖它，调整总名额时作为版本乐观锁并随每次变更自增 */
    private Integer version;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
