package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("staff_assignments")
public class StaffAssignment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long verifierId;
    private Long sessionId;
    private Long assignedBy;
    private LocalDateTime createdAt;
}
