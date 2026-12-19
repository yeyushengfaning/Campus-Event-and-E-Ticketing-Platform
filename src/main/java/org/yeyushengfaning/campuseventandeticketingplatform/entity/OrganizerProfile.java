package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 组织者资料实体，对应 {@code organizer_profiles} 表。
 * 用于补充组织者账号的机构名称、联系方式与简介，一一对应 {@link User} 中的组织者账号。
 */
@Data
@TableName("organizer_profiles")
public class OrganizerProfile {
    /** 主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 关联的用户 ID（对应 users.id，仅角色为 ORGANIZER 的用户会拥有资料） */
    private Long userId;
    /** 组织 / 社团名称 */
    private String orgName;
    /** 联系方式（电话或邮箱等，展示在活动详情的主办方信息中） */
    private String contact;
    /** 组织简介 */
    private String description;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
