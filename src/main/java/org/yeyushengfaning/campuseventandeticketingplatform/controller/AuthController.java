package org.yeyushengfaning.campuseventandeticketingplatform.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ApiResponse;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AuthDtos.AuthResponse;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AuthDtos.LoginRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AuthDtos.RegisterRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AuthDtos.UpdateProfileRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AuthDtos.UserView;
import org.yeyushengfaning.campuseventandeticketingplatform.security.SecurityUtil;
import org.yeyushengfaning.campuseventandeticketingplatform.service.AuthService;
import org.yeyushengfaning.campuseventandeticketingplatform.service.FileStorageService;

import java.util.Map;

@Tag(name = "认证与个人资料")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final FileStorageService fileStorageService;

    @Operation(summary = "参与者注册（注册后默认 PARTICIPANT 角色并返回 JWT）")
    @PostMapping("/register")
    public ApiResponse<AuthResponse> register(@Valid @RequestBody RegisterRequest req) {
        return ApiResponse.ok(authService.register(req));
    }

    @Operation(summary = "账号登录（返回 JWT 与用户信息）")
    @PostMapping("/login")
    public ApiResponse<AuthResponse> login(@Valid @RequestBody LoginRequest req) {
        return ApiResponse.ok(authService.login(req));
    }

    @Operation(summary = "退出登录（JWT 无状态，由前端清除令牌）")
    @PostMapping("/logout")
    public ApiResponse<Void> logout() {
        return ApiResponse.ok();
    }

    @Operation(summary = "获取当前登录用户信息")
    @GetMapping("/me")
    public ApiResponse<UserView> me() {
        return ApiResponse.ok(authService.me(SecurityUtil.currentUserId()));
    }

    @Operation(summary = "修改个人资料（昵称、手机号、邮箱、学号、头像地址）")
    @PutMapping("/profile")
    public ApiResponse<UserView> updateProfile(@Valid @RequestBody UpdateProfileRequest req) {
        return ApiResponse.ok(authService.updateProfile(SecurityUtil.currentUserId(), req));
    }

    @Operation(summary = "上传头像并保存到个人资料")
    @PostMapping("/avatar")
    public ApiResponse<UserView> uploadAvatar(@RequestParam("file") MultipartFile file) {
        Long userId = SecurityUtil.currentUserId();
        String url = fileStorageService.storeImage(file);
        return ApiResponse.ok(authService.updateProfile(userId, new UpdateProfileRequest(null, null, null, null, url)));
    }
}
