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

/**
 * 账号服务：参与者注册、登录、当前用户查询与个人资料维护。
 * 注册只能创建 PARTICIPANT 角色账号；登录成功签发 JWT，后续接口按令牌中的身份鉴权。
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserMapper userMapper;
    private final OrganizerProfileMapper organizerProfileMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    /**
     * 注册参与者账号并直接返回登录令牌（注册即登录）。
     * 角色固定为 PARTICIPANT，不能通过请求参数提权。
     *
     * @param req 注册请求（用户名、密码、可选昵称 / 学号 / 手机 / 邮箱）
     * @return 包含 JWT 令牌与用户资料的登录响应
     * @throws BizException 用户名或学号已存在时返回 CONFLICT
     */
    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String username = req.username().strip();
        // 用户名全局唯一校验
        if (userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getUsername, username)) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "用户名已被占用");
        }
        String studentNo = blankToNull(req.studentNo());
        // 学号非空时也要求全局唯一
        if (studentNo != null && userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getStudentNo, studentNo)) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "该学号已被注册");
        }
        User user = new User();
        user.setUsername(username);
        // 密码用 BCrypt 加密后存储，数据库不保存明文
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        // 自助注册只能是参与者，组织者 / 核验员 / 管理员必须由运营后台创建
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

    /**
     * 用户名 + 密码登录；密码与哈希比对通过且账号处于 ACTIVE 状态才签发令牌。
     *
     * @param req 登录请求（用户名、密码）
     * @return JWT 令牌与用户资料
     * @throws BizException 用户名或密码错误返回 UNAUTHORIZED；账号被禁用返回 FORBIDDEN
     */
    public AuthResponse login(LoginRequest req) {
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getUsername, req.username().strip()));
        // 用户不存在与密码错误返回同一提示，避免泄露账号是否存在
        if (user == null || !passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        if (!Enums.UserStatus.ACTIVE.name().equals(user.getStatus())) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已被禁用，请联系平台运营");
        }
        return new AuthResponse(jwtUtil.generateToken(user.getId(), user.getUsername(), user.getRole()), toView(user));
    }

    /**
     * 查询当前登录用户资料。
     *
     * @param userId 当前登录用户 ID（来自 JWT）
     * @return 用户资料视图
     * @throws BizException 用户不存在时返回 UNAUTHORIZED
     */
    public UserView me(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return toView(user);
    }

    /**
     * 更新当前用户资料；请求字段为 null 表示不修改，空白字符串会被规范化为 null。
     * 修改学号时校验不能与其他账号重复。
     *
     * @param userId 当前登录用户 ID
     * @param req    资料更新请求
     * @return 更新后的用户资料视图
     * @throws BizException 用户不存在返回 UNAUTHORIZED；学号冲突返回 CONFLICT
     */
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
            // 只有学号发生变化时才查重，排除自己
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

    /**
     * 将用户实体转换为资料视图；组织者角色额外查询并携带组织 / 社团名称。
     *
     * @param user 用户实体
     * @return 用户资料视图
     */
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

    /**
     * 去除首尾空白；空白字符串转成 null，便于统一处理可选字段。
     */
    private static String blankToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip();
        return t.isEmpty() ? null : t;
    }
}
