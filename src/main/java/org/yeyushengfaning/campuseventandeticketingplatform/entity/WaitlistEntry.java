package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 候补记录实体，对应 {@code waitlist_entries} 表。
 * 票种满额后用户可进入候补队列，按加入顺序（id 升序）在有名额释放时收到通知。
 */
@Data
@TableName("waitlist_entries")
public class WaitlistEntry {
    /** 候补记录主键 ID（数据库自增；同时决定候补排队顺序） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 场次 ID（对应 event_sessions.id） */
    private Long sessionId;
    /** 票种 ID（对应 ticket_types.id） */
    private Long ticketTypeId;
    /** 候补用户 ID（对应 users.id） */
    private Long userId;
    /** 关联的候补报名记录 ID（对应 registrations.id，状态为 WAITLISTED） */
    private Long registrationId;
    /** 候补状态：WAITING 排队中 / NOTIFIED 已通知名额释放 / FULFILLED 已成功报名 / CANCELLED 已取消 */
    private String status;
    /** 名额释放通知时间（状态变为 NOTIFIED 时写入） */
    private LocalDateTime notifiedAt;
    /** 加入候补的时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
