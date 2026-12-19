package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("checkin_records")
public class CheckinRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long ticketId;
    private String ticketNo;
    private Long eventId;
    private Long sessionId;
    private Long verifierId;
    private String deviceInfo;
    private LocalDateTime checkedInAt;
}
