package org.yeyushengfaning.campuseventandeticketingplatform.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * 账号注册、登录、资料维护相关的请求与视图 DTO。
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    /**
     * 参与者注册请求。注册只能创建 PARTICIPANT 角色账号，不能自行指定角色。
     *
     * @param username  登录用户名，3-30 位，全局唯一
     * @param password  登录密码，6-64 位
     * @param nickname  昵称，可选，为空时默认取用户名
     * @param studentNo 学号，可选，非空时全局唯一
     * @param phone     手机号，可选
     * @param email     邮箱，可选
     */
    public record RegisterRequest(
            @NotBlank(message = "用户名不能为空") @Size(min = 3, max = 30, message = "用户名长度为 3-30 位") String username,
            @NotBlank(message = "密码不能为空") @Size(min = 6, max = 64, message = "密码长度为 6-64 位") String password,
            @Size(max = 50, message = "昵称最长 50 位") String nickname,
            @Size(max = 30, message = "学号最长 30 位") String studentNo,
            @Size(max = 20, message = "手机号最长 20 位") String phone,
            @Email(message = "邮箱格式不正确") @Size(max = 100, message = "邮箱最长 100 位") String email) {
    }

    /**
     * 登录请求。
     *
     * @param username 登录用户名
     * @param password 登录密码（明文传输，服务端与 BCrypt 哈希比对）
     */
    public record LoginRequest(
            @NotBlank(message = "用户名不能为空") String username,
            @NotBlank(message = "密码不能为空") String password) {
    }

    /**
     * 更新个人资料请求；字段为 null 表示不修改该项。
     *
     * @param nickname  昵称，最长 50 位
     * @param phone     手机号，最长 20 位
     * @param email     邮箱，最长 100 位
     * @param studentNo 学号，最长 30 位；修改时校验不能与其他账号重复
     * @param avatarUrl 头像访问地址，最长 255 位
     */
    public record UpdateProfileRequest(
            @Size(max = 50, message = "昵称最长 50 位") String nickname,
            @Size(max = 20, message = "手机号最长 20 位") String phone,
            @Email(message = "邮箱格式不正确") @Size(max = 100, message = "邮箱最长 100 位") String email,
            @Size(max = 30, message = "学号最长 30 位") String studentNo,
            @Size(max = 255, message = "头像地址过长") String avatarUrl) {
    }

    /**
     * 当前登录用户的资料视图。
     *
     * @param id        用户 ID
     * @param username  登录用户名
     * @param role      角色：PARTICIPANT 参与者 / ORGANIZER 组织者 / VERIFIER 核验员 / ADMIN 运营管理员
     * @param status    账号状态：ACTIVE 正常 / DISABLED 已禁用
     * @param nickname  昵称
     * @param studentNo 学号
     * @param phone     手机号
     * @param email     邮箱
     * @param avatarUrl 头像访问地址
     * @param orgName   组织 / 社团名称，仅 ORGANIZER 角色有值
     * @param createdAt 账号创建时间
     */
    public record UserView(
            Long id,
            String username,
            String role,
            String status,
            String nickname,
            String studentNo,
            String phone,
            String email,
            String avatarUrl,
            String orgName,
            LocalDateTime createdAt) {
    }

    /**
     * 登录 / 注册成功后的响应。
     *
     * @param token JWT 访问令牌，前端放在 Authorization 请求头中随请求发送
     * @param user  当前登录用户资料视图
     */
    public record AuthResponse(String token, UserView user) {
    }
}
