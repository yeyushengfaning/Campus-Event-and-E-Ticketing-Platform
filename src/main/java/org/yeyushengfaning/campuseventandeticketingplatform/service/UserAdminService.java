package org.yeyushengfaning.campuseventandeticketingplatform.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.CreateUserRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.StaffAssignRequest;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AdminDtos.StaffAssignmentView;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.AuthDtos.UserView;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Event;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.EventSession;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.OrganizerProfile;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.StaffAssignment;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.User;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Venue;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.EventSessionMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.OrganizerProfileMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.StaffAssignmentMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.UserMapper;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.VenueMapper;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 运营后台：用户与角色管理、核验员场次分配。
 */
@Service
@RequiredArgsConstructor
public class UserAdminService {

    private final UserMapper userMapper;
    private final OrganizerProfileMapper organizerProfileMapper;
    private final StaffAssignmentMapper staffAssignmentMapper;
    private final EventSessionMapper sessionMapper;
    private final EventMapper eventMapper;
    private final VenueMapper venueMapper;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;

    public PageResult<UserView> listUsers(String role, String keyword, int page, int size) {
        LambdaQueryWrapper<User> qw = new LambdaQueryWrapper<User>()
                .eq(role != null && !role.isBlank(), User::getRole, role)
                .orderByAsc(User::getId);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.strip();
            qw.and(w -> w.like(User::getUsername, kw).or().like(User::getNickname, kw).or().like(User::getStudentNo, kw));
        }
        Page<User> p = userMapper.selectPage(new Page<>(page, size), qw);
        List<UserView> views = p.getRecords().stream().map(authService::toView).toList();
        return new PageResult<>(views, p.getTotal(), p.getCurrent(), p.getSize());
    }

    @Transactional
    public UserView createUser(CreateUserRequest req) {
        String role = req.role().strip().toUpperCase();
        if (!Enums.Role.ORGANIZER.name().equals(role) && !Enums.Role.VERIFIER.name().equals(role)
                && !Enums.Role.ADMIN.name().equals(role)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "通过后台创建的账号角色只能为 ORGANIZER、VERIFIER 或 ADMIN");
        }
        String username = req.username().strip();
        if (userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getUsername, username)) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "用户名已被占用");
        }
        String studentNo = blankToNull(req.studentNo());
        if (studentNo != null && userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getStudentNo, studentNo)) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "该学号已被使用");
        }
        User user = new User();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setRole(role);
        user.setStatus(Enums.UserStatus.ACTIVE.name());
        user.setNickname(blankToNull(req.nickname()) == null ? username : req.nickname().strip());
        user.setStudentNo(studentNo);
        user.setPhone(blankToNull(req.phone()));
        user.setEmail(blankToNull(req.email()));
        LocalDateTime now = LocalDateTime.now();
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.CONFLICT, "用户名或学号已存在");
        }
        if (Enums.Role.ORGANIZER.name().equals(role)) {
            OrganizerProfile profile = new OrganizerProfile();
            profile.setUserId(user.getId());
            profile.setOrgName(blankToNull(req.orgName()) == null ? user.getNickname() : req.orgName().strip());
            profile.setContact(blankToNull(req.contact()));
            profile.setCreatedAt(now);
            profile.setUpdatedAt(now);
            organizerProfileMapper.insert(profile);
        }
        return authService.toView(user);
    }

    @Transactional
    public UserView updateRole(Long operatorId, Long userId, String role) {
        String newRole = role.strip().toUpperCase();
        boolean valid = false;
        for (Enums.Role r : Enums.Role.values()) {
            if (r.name().equals(newRole)) {
                valid = true;
                break;
            }
        }
        if (!valid) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的角色");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        if (operatorId.equals(userId) && !Enums.Role.ADMIN.name().equals(newRole)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不能修改自己的运营角色");
        }
        LocalDateTime now = LocalDateTime.now();
        user.setRole(newRole);
        user.setUpdatedAt(now);
        userMapper.updateById(user);
        if (Enums.Role.ORGANIZER.name().equals(newRole) && organizerProfileMapper.selectCount(
                new LambdaQueryWrapper<OrganizerProfile>().eq(OrganizerProfile::getUserId, userId)) == 0) {
            OrganizerProfile profile = new OrganizerProfile();
            profile.setUserId(userId);
            profile.setOrgName(user.getNickname() != null ? user.getNickname() : user.getUsername());
            profile.setCreatedAt(now);
            profile.setUpdatedAt(now);
            organizerProfileMapper.insert(profile);
        }
        return authService.toView(user);
    }

    @Transactional
    public UserView updateStatus(Long operatorId, Long userId, String status) {
        String newStatus = status.strip().toUpperCase();
        if (!Enums.UserStatus.ACTIVE.name().equals(newStatus) && !Enums.UserStatus.DISABLED.name().equals(newStatus)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "状态只能为 ACTIVE 或 DISABLED");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        if (operatorId.equals(userId) && Enums.UserStatus.DISABLED.name().equals(newStatus)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不能禁用当前登录的运营账号");
        }
        user.setStatus(newStatus);
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(user);
        return authService.toView(user);
    }

    public PageResult<StaffAssignmentView> listAssignments(Long verifierId, int page, int size) {
        LambdaQueryWrapper<StaffAssignment> qw = new LambdaQueryWrapper<StaffAssignment>()
                .eq(verifierId != null, StaffAssignment::getVerifierId, verifierId)
                .orderByDesc(StaffAssignment::getId);
        Page<StaffAssignment> p = staffAssignmentMapper.selectPage(new Page<>(page, size), qw);
        List<StaffAssignmentView> views = p.getRecords().stream().map(this::toAssignmentView).toList();
        return new PageResult<>(views, p.getTotal(), p.getCurrent(), p.getSize());
    }

    @Transactional
    public StaffAssignmentView assignStaff(Long adminId, StaffAssignRequest req) {
        User verifier = userMapper.selectById(req.verifierId());
        if (verifier == null || !Enums.Role.VERIFIER.name().equals(verifier.getRole())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "指定用户不存在或不是核验员角色");
        }
        EventSession session = sessionMapper.selectById(req.sessionId());
        if (session == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "场次不存在");
        }
        if (staffAssignmentMapper.selectCount(new LambdaQueryWrapper<StaffAssignment>()
                .eq(StaffAssignment::getVerifierId, req.verifierId())
                .eq(StaffAssignment::getSessionId, req.sessionId())) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "该核验员已分配到此场次");
        }
        StaffAssignment a = new StaffAssignment();
        a.setVerifierId(req.verifierId());
        a.setSessionId(req.sessionId());
        a.setAssignedBy(adminId);
        a.setCreatedAt(LocalDateTime.now());
        try {
            staffAssignmentMapper.insert(a);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.CONFLICT, "该核验员已分配到此场次");
        }
        return toAssignmentView(a);
    }

    @Transactional
    public void removeAssignment(Long assignmentId) {
        StaffAssignment a = staffAssignmentMapper.selectById(assignmentId);
        if (a == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "分配记录不存在");
        }
        staffAssignmentMapper.deleteById(assignmentId);
    }

    private StaffAssignmentView toAssignmentView(StaffAssignment a) {
        User verifier = userMapper.selectById(a.getVerifierId());
        EventSession session = sessionMapper.selectById(a.getSessionId());
        Event event = session != null ? eventMapper.selectById(session.getEventId()) : null;
        Venue venue = session != null && session.getVenueId() != null ? venueMapper.selectById(session.getVenueId()) : null;
        return new StaffAssignmentView(a.getId(), a.getVerifierId(),
                verifier != null ? verifier.getNickname() : null, a.getSessionId(),
                session != null ? session.getEventId() : null, event != null ? event.getTitle() : null,
                session != null ? session.getStartTime() : null, session != null ? session.getEndTime() : null,
                venue != null ? venue.getName() : null);
    }

    private static String blankToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip();
        return t.isEmpty() ? null : t;
    }
}
