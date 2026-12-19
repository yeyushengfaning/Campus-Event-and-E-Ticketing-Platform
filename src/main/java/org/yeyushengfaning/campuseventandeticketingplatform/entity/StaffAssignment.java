package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 核验员场次分配实体，对应 {@code staff_assignments} 表。
 * 只有被分配到某场次的核验员才允许核验该场次的电子票。
 */
@Data
@TableName("staff_assignments")
public class StaffAssignment {
    /** 分配记录主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 核验员用户 ID（对应 users.id） */
    private Long verifierId;
    /** 被分配的场次 ID（对应 event_sessions.id） */
    private Long sessionId;
    /** 执行分配的操作人用户 ID（运营管理员，对应 users.id） */
    private Long assignedBy;
    /** 分配时间 */
    private LocalDateTime createdAt;
}
