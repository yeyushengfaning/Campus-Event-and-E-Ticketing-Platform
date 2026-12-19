package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 活动实体，对应 {@code events} 表。
 * 保存活动的展示信息、所属组织者以及审核 / 发布流转状态。
 */
@Data
@TableName("events")
public class Event {
    /** 活动主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 活动标题 */
    private String title;
    /** 活动分类（用于公开检索与「已发布分类」字典） */
    private String category;
    /** 活动标签，多个标签以英文逗号分隔 */
    private String tags;
    /** 活动地点说明文本（用于展示；具体场次地点以场次关联的场地为准） */
    private String location;
    /** 主办组织者的用户 ID（对应 users.id） */
    private Long organizerId;
    /** 活动封面图片地址 */
    private String coverUrl;
    /** 活动详细介绍 */
    private String description;
    /** 参与须知 */
    private String notice;
    /** 活动状态：PENDING_REVIEW 待审核 / PUBLISHED 已发布 / REJECTED 已驳回 / OFFLINE 已下架 / FINISHED 已结束 */
    private String status;
    /** 驳回原因（仅状态为 REJECTED 时有值） */
    private String rejectReason;
    /** 审核人用户 ID（运营管理员，对应 users.id） */
    private Long reviewedBy;
    /** 审核完成时间 */
    private LocalDateTime reviewedAt;
    /** 审核通过并发布的时间 */
    private LocalDateTime publishedAt;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
