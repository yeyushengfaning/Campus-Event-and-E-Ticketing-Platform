package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 电子票实体，对应 {@code tickets} 表。
 * 报名确认后生成唯一电子票（一报名一票），用于现场扫码核验与入场状态追踪。
 */
@Data
@TableName("tickets")
public class Ticket {
    /** 电子票主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 票号（业务唯一，二维码内容中包含该票号与签名） */
    private String ticketNo;
    /** 关联报名 ID（对应 registrations.id，唯一约束保证一报名一票） */
    private Long registrationId;
    /** 活动 ID（对应 events.id） */
    private Long eventId;
    /** 场次 ID（对应 event_sessions.id） */
    private Long sessionId;
    /** 持票用户 ID（对应 users.id） */
    private Long userId;
    /** 票种 ID（对应 ticket_types.id） */
    private Long ticketTypeId;
    /** 电子票状态：VALID 有效 / USED 已核验 / VOID 已作废（取消、退票或订单过期时置为 VOID） */
    private String status;
    /** 首次核验入场时间（核验成功时写入，重复核验不会覆盖） */
    private LocalDateTime checkedInAt;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
