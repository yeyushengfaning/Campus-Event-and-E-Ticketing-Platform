package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户实体，对应 {@code users} 表。
 * 承载平台全部角色（参与者、组织者、核验员、运营管理员）的登录账号与基础资料。
 */
@Data
@TableName("users")
public class User {
    /** 用户主键 ID（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 登录用户名，全局唯一 */
    private String username;
    /** BCrypt 加密后的密码哈希，禁止存储明文密码 */
    private String passwordHash;
    /** 角色：PARTICIPANT 参与者 / ORGANIZER 组织者 / VERIFIER 核验员 / ADMIN 运营管理员 */
    private String role;
    /** 账号状态：ACTIVE 正常 / DISABLED 已禁用（禁用后登录与旧 JWT 均失效） */
    private String status;
    /** 昵称（展示名称，未填写时默认取用户名） */
    private String nickname;
    /** 学号，可为空；非空时全局唯一 */
    private String studentNo;
    /** 手机号（组织者名单与 AI 工具日志中会脱敏展示） */
    private String phone;
    /** 邮箱 */
    private String email;
    /** 头像图片访问地址 */
    private String avatarUrl;
    /** 账号创建时间 */
    private LocalDateTime createdAt;
    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
