package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 活动场次实体，对应 {@code event_sessions} 表。
 * 一个活动可包含多个场次，每个场次在指定场地的一段时间内举办，并拥有独立票种。
 */
@Data
@TableName("event_sessions")
public class EventSession {
    /** 场次主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 所属活动 ID（对应 events.id） */
    private Long eventId;
    /** 举办场地 ID（对应 venues.id） */
    private Long venueId;
    /** 场次开始时间 */
    private LocalDateTime startTime;
    /** 场次结束时间（必须晚于开始时间） */
    private LocalDateTime endTime;
    /** 报名截止时间（到达该时间后不可再报名 / 候补） */
    private LocalDateTime registrationDeadline;
    /** 场次状态：ACTIVE 正常开放；非 ACTIVE 时视为停用，不开放报名 */
    private String status;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
