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

    /**
     * 分页查询用户列表，可按角色精确筛选、按关键词模糊匹配用户名 / 昵称 / 学号。
     *
     * @param role    角色筛选，可为空
     * @param keyword 关键词，可为空
     * @param page    页码（从 1 开始）
     * @param size    每页条数
     * @return 用户资料分页结果（按用户 ID 升序）
     */
    public PageResult<UserView> listUsers(String role, String keyword, int page, int size) {
        LambdaQueryWrapper<User> qw = new LambdaQueryWrapper<User>()
                .eq(role != null && !role.isBlank(), User::getRole, role)
                .orderByAsc(User::getId);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.strip();
            // 关键词在用户名、昵称、学号三列中任意匹配即可
            qw.and(w -> w.like(User::getUsername, kw).or().like(User::getNickname, kw).or().like(User::getStudentNo, kw));
        }
        Page<User> p = userMapper.selectPage(new Page<>(page, size), qw);
        List<UserView> views = p.getRecords().stream().map(authService::toView).toList();
        return new PageResult<>(views, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /**
     * 运营后台创建后台账号（组织者 / 核验员 / 管理员），不能创建参与者。
     * 创建组织者账号时同步建立组织者资料记录（默认以昵称或用户名作为组织名称）。
     *
     * @param req 创建账号请求
     * @return 新用户资料视图
     * @throws BizException 角色非法或用户名 / 学号重复时抛出
     */
    @Transactional
    public UserView createUser(CreateUserRequest req) {
        String role = req.role().strip().toUpperCase();
        // 后台只能创建 ORGANIZER / VERIFIER / ADMIN，参与者只能自助注册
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
            // 唯一索引兜底并发下的重复创建
            throw new BizException(ErrorCode.CONFLICT, "用户名或学号已存在");
        }
        // 组织者账号需要额外建立组织者资料（机构名称、联系方式）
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

    /**
     * 调整用户角色；不能把当前登录的管理员自己降级为非 ADMIN。
     * 若调整为组织者且尚无组织者资料，会补建一条默认资料。
     *
     * @param operatorId 当前操作的管理员用户 ID
     * @param userId     被调整的用户 ID
     * @param role       目标角色：PARTICIPANT / ORGANIZER / VERIFIER / ADMIN
     * @return 更新后的用户资料视图
     * @throws BizException 角色非法、用户不存在或试图降级自己时抛出
     */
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
        // 防止管理员把自己降级导致后台失去管理入口
        if (operatorId.equals(userId) && !Enums.Role.ADMIN.name().equals(newRole)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不能修改自己的运营角色");
        }
        LocalDateTime now = LocalDateTime.now();
        user.setRole(newRole);
        user.setUpdatedAt(now);
        userMapper.updateById(user);
        // 升为组织者时补齐组织者资料（幂等：已有资料则不重复创建）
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

    /**
     * 启用或禁用用户；不能禁用当前登录的管理员自己。
     * 被禁用用户的旧 JWT 会在后续鉴权时因账号非 ACTIVE 而失效。
     *
     * @param operatorId 当前操作的管理员用户 ID
     * @param userId     被操作用户 ID
     * @param status     目标状态：ACTIVE 正常 / DISABLED 禁用
     * @return 更新后的用户资料视图
     * @throws BizException 状态非法、用户不存在或试图禁用自己时抛出
     */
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

    /**
     * 分页查询核验员场次分配记录，可按核验员筛选，按分配记录 ID 倒序。
     *
     * @param verifierId 核验员用户 ID，可为空
     * @param page       页码（从 1 开始）
     * @param size       每页条数
     * @return 分配记录分页结果
     */
    public PageResult<StaffAssignmentView> listAssignments(Long verifierId, int page, int size) {
        LambdaQueryWrapper<StaffAssignment> qw = new LambdaQueryWrapper<StaffAssignment>()
                .eq(verifierId != null, StaffAssignment::getVerifierId, verifierId)
                .orderByDesc(StaffAssignment::getId);
        Page<StaffAssignment> p = staffAssignmentMapper.selectPage(new Page<>(page, size), qw);
        List<StaffAssignmentView> views = p.getRecords().stream().map(this::toAssignmentView).toList();
        return new PageResult<>(views, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /**
     * 将场次分配给核验员；目标用户必须是 VERIFIER 角色，场次必须存在，重复分配返回 409。
     *
     * @param adminId 执行分配的管理员用户 ID
     * @param req     分配请求（核验员 ID、场次 ID）
     * @return 新增的分配记录视图
     * @throws BizException 核验员非法、场次不存在或重复分配时抛出
     */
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
        // 先查重给出明确提示，唯一索引在并发下兜底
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

    /**
     * 取消一条核验员场次分配记录。
     *
     * @param assignmentId 分配记录 ID
     * @throws BizException 分配记录不存在时返回 NOT_FOUND
     */
    @Transactional
    public void removeAssignment(Long assignmentId) {
        StaffAssignment a = staffAssignmentMapper.selectById(assignmentId);
        if (a == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "分配记录不存在");
        }
        staffAssignmentMapper.deleteById(assignmentId);
    }

    /**
     * 将分配记录拼装为视图：补充核验员昵称、活动信息、场次时间与场地名称。
     *
     * @param a 分配记录实体
     * @return 分配记录视图
     */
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

    /**
     * 去除首尾空白；空白字符串转成 null。
     */
    private static String blankToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip();
        return t.isEmpty() ? null : t;
    }
}
