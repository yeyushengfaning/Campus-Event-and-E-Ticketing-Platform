package org.yeyushengfaning.campuseventandeticketingplatform.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AuthDtos.AuthResponse;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AuthDtos.LoginRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AuthDtos.RegisterRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AuthDtos.UpdateProfileRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AuthDtos.UserView;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.OrganizerProfile;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.User;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.OrganizerProfileMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.UserMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.security.JwtUtil;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserMapper userMapper;
    private final OrganizerProfileMapper organizerProfileMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String username = req.username().strip();
        if (userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getUsername, username)) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "用户名已被占用");
        }
        String studentNo = blankToNull(req.studentNo());
        if (studentNo != null && userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getStudentNo, studentNo)) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "该学号已被注册");
        }
        User user = new User();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setRole(Enums.Role.PARTICIPANT.name());
        user.setStatus(Enums.UserStatus.ACTIVE.name());
        user.setNickname(blankToNull(req.nickname()) == null ? username : req.nickname().strip());
        user.setStudentNo(studentNo);
        user.setPhone(blankToNull(req.phone()));
        user.setEmail(blankToNull(req.email()));
        LocalDateTime now = LocalDateTime.now();
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        userMapper.insert(user);
        return new AuthResponse(jwtUtil.generateToken(user.getId(), user.getUsername(), user.getRole()), toView(user));
    }

    public AuthResponse login(LoginRequest req) {
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getUsername, req.username().strip()));
        if (user == null || !passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        if (!Enums.UserStatus.ACTIVE.name().equals(user.getStatus())) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已被禁用，请联系平台运营");
        }
        return new AuthResponse(jwtUtil.generateToken(user.getId(), user.getUsername(), user.getRole()), toView(user));
    }

    public UserView me(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return toView(user);
    }

    @Transactional
    public UserView updateProfile(Long userId, UpdateProfileRequest req) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (req.nickname() != null) {
            user.setNickname(blankToNull(req.nickname()));
        }
        if (req.phone() != null) {
            user.setPhone(blankToNull(req.phone()));
        }
        if (req.email() != null) {
            user.setEmail(blankToNull(req.email()));
        }
        if (req.avatarUrl() != null) {
            user.setAvatarUrl(blankToNull(req.avatarUrl()));
        }
        if (req.studentNo() != null) {
            String studentNo = blankToNull(req.studentNo());
            if (studentNo != null && !studentNo.equals(user.getStudentNo())) {
                long dup = userMapper.selectCount(new LambdaQueryWrapper<User>()
                        .eq(User::getStudentNo, studentNo).ne(User::getId, userId));
                if (dup > 0) {
                    throw new BizException(ErrorCode.CONFLICT, "该学号已被其他账号使用");
                }
            }
            user.setStudentNo(studentNo);
        }
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(user);
        return toView(user);
    }

    public UserView toView(User user) {
        String orgName = null;
        if (Enums.Role.ORGANIZER.name().equals(user.getRole())) {
            OrganizerProfile profile = organizerProfileMapper.selectOne(
                    new LambdaQueryWrapper<OrganizerProfile>().eq(OrganizerProfile::getUserId, user.getId()));
            if (profile != null) {
                orgName = profile.getOrgName();
            }
        }
        return new UserView(user.getId(), user.getUsername(), user.getRole(), user.getStatus(), user.getNickname(),
                user.getStudentNo(), user.getPhone(), user.getEmail(), user.getAvatarUrl(), orgName, user.getCreatedAt());
    }

    private static String blankToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip();
        return t.isEmpty() ? null : t;
    }
}
