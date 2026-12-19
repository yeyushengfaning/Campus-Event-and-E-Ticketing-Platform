package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("waitlist_entries")
public class WaitlistEntry {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sessionId;
    private Long ticketTypeId;
    private Long userId;
    private Long registrationId;
    private String status;
    private LocalDateTime notifiedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
