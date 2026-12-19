package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ticket_types")
public class TicketType {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sessionId;
    private String name;
    private String kind;
    private BigDecimal price;
    private Integer totalQuota;
    private Integer remainingQuota;
    private Integer maxPerUser;
    private String status;
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
