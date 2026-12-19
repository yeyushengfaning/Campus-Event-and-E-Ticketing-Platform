package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("event_sessions")
public class EventSession {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long eventId;
    private Long venueId;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private LocalDateTime registrationDeadline;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
