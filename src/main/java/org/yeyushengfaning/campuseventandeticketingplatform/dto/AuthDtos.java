package org.yeyushengfaning.campuseventandeticketingplatform.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank(message = "用户名不能为空") @Size(min = 3, max = 30, message = "用户名长度为 3-30 位") String username,
            @NotBlank(message = "密码不能为空") @Size(min = 6, max = 64, message = "密码长度为 6-64 位") String password,
            @Size(max = 50, message = "昵称最长 50 位") String nickname,
            @Size(max = 30, message = "学号最长 30 位") String studentNo,
            @Size(max = 20, message = "手机号最长 20 位") String phone,
            @Email(message = "邮箱格式不正确") @Size(max = 100, message = "邮箱最长 100 位") String email) {
    }

    public record LoginRequest(
            @NotBlank(message = "用户名不能为空") String username,
            @NotBlank(message = "密码不能为空") String password) {
    }

    public record UpdateProfileRequest(
            @Size(max = 50, message = "昵称最长 50 位") String nickname,
            @Size(max = 20, message = "手机号最长 20 位") String phone,
            @Email(message = "邮箱格式不正确") @Size(max = 100, message = "邮箱最长 100 位") String email,
            @Size(max = 30, message = "学号最长 30 位") String studentNo,
            @Size(max = 255, message = "头像地址过长") String avatarUrl) {
    }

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

    public record AuthResponse(String token, UserView user) {
    }
}
