package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("ticket_inventory_audits")
public class TicketInventoryAudit {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long ticketTypeId;
    private Integer oldTotalQuota;
    private Integer newTotalQuota;
    private String reason;
    private Long operatorId;
    private LocalDateTime createdAt;
}
