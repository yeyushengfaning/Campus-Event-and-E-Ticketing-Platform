package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 核验记录实体，对应 {@code checkin_records} 表。
 * 一张电子票只允许成功核验一次，唯一约束兜底并发重复核验。
 */
@Data
@TableName("checkin_records")
public class CheckinRecord {
    /** 核验记录主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 电子票 ID（对应 tickets.id，唯一，一张票仅一条核验记录） */
    private Long ticketId;
    /** 票号快照（便于核验记录直接查询展示） */
    private String ticketNo;
    /** 活动 ID（对应 events.id） */
    private Long eventId;
    /** 场次 ID（对应 event_sessions.id） */
    private Long sessionId;
    /** 核验员用户 ID（对应 users.id） */
    private Long verifierId;
    /** 核验设备信息（页面传入的浏览器或设备标识） */
    private String deviceInfo;
    /** 核验完成时间 */
    private LocalDateTime checkedInAt;
}
