package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("registrations")
public class Registration {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String registrationNo;
    private Long userId;
    private Long eventId;
    private Long sessionId;
    private Long ticketTypeId;
    private String status;
    private Long orderId;
    private String idempotencyKey;
    private LocalDateTime cancelledAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
