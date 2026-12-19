package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 场地实体，对应 {@code venues} 表。
 * 场次需要关联具体场地，场地的容量与启停状态影响可安排场次与公开场地字典。
 */
@Data
@TableName("venues")
public class Venue {
    /** 场地主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 场地名称（全局唯一） */
    private String name;
    /** 场地位置（校区 / 楼栋等） */
    private String location;
    /** 场地容量（人数上限） */
    private Integer capacity;
    /** 场地状态：ACTIVE 启用 / DISABLED 停用（停用后不在启用场地列表中展示） */
    private String status;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
