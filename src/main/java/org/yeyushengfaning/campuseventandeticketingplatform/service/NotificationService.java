package org.yeyushengfaning.campuseventandeticketingplatform.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.Enums;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.common.PageResult;
import org.yeyushengfaning.campuseventandeticketingplatform.dto.NotificationDtos.NotificationView;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Notification;
import org.yeyushengfaning.campuseventandeticketingplatform.mapper.NotificationMapper;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 站内通知服务：写入通知、列表分页、未读数统计与标记已读。
 * 所有查询与更新都限定在通知归属用户名下，跨用户访问按「不存在」处理（404）。
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationMapper notificationMapper;

    /**
     * 发送一条站内通知（初始为未读）。通常在业务事务中直接调用，随业务一起提交。
     *
     * @param userId  接收用户 ID
     * @param type    通知类型
     * @param title   通知标题
     * @param content 通知正文
     * @param bizId   关联业务 ID（活动 / 报名等，可为空）
     */
    public void send(Long userId, Enums.NotificationType type, String title, String content, Long bizId) {
        Notification n = new Notification();
        n.setUserId(userId);
        n.setType(type.name());
        n.setTitle(title);
        n.setContent(content);
        n.setBizId(bizId);
        n.setIsRead(0);
        n.setCreatedAt(LocalDateTime.now());
        notificationMapper.insert(n);
    }

    /**
     * 判断某用户是否已收到过指定类型和业务 ID 的通知，用于避免重复发送（如开场前提醒）。
     *
     * @param userId 接收用户 ID
     * @param type   通知类型
     * @param bizId  关联业务 ID
     * @return 已存在返回 true
     */
    public boolean exists(Long userId, Enums.NotificationType type, Long bizId) {
        return notificationMapper.selectCount(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(Notification::getType, type.name())
                .eq(Notification::getBizId, bizId)) > 0;
    }

    /**
     * 分页查询当前用户的通知列表，按创建时间倒序（同一时间按 ID 倒序）。
     *
     * @param userId     当前用户 ID
     * @param unreadOnly 是否只看未读
     * @param page       页码（从 1 开始）
     * @param size       每页条数
     * @return 通知分页结果
     */
    public PageResult<NotificationView> list(Long userId, boolean unreadOnly, int page, int size) {
        LambdaQueryWrapper<Notification> qw = new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(unreadOnly, Notification::getIsRead, 0)
                .orderByDesc(Notification::getCreatedAt)
                .orderByDesc(Notification::getId);
        Page<Notification> p = notificationMapper.selectPage(new Page<>(page, size), qw);
        List<NotificationView> views = p.getRecords().stream().map(this::toView).toList();
        return new PageResult<>(views, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /**
     * 统计当前用户的未读通知数量。
     *
     * @param userId 当前用户 ID
     * @return 未读通知条数
     */
    public long unreadCount(Long userId) {
        return notificationMapper.selectCount(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(Notification::getIsRead, 0));
    }

    /**
     * 将指定通知标记为已读；通知不存在或不属于当前用户时返回 404，已读时幂等直接返回。
     *
     * @param userId 当前用户 ID
     * @param id     通知 ID
     * @throws BizException 通知不存在或不属于当前用户时返回 NOT_FOUND
     */
    public void markRead(Long userId, Long id) {
        Notification n = notificationMapper.selectById(id);
        if (n == null || !n.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "消息不存在");
        }
        if (n.getIsRead() != null && n.getIsRead() == 1) {
            return;
        }
        notificationMapper.update(null, new LambdaUpdateWrapper<Notification>()
                .eq(Notification::getId, id)
                .eq(Notification::getUserId, userId)
                .set(Notification::getIsRead, 1)
                .set(Notification::getReadAt, LocalDateTime.now()));
    }

    /**
     * 将当前用户全部未读通知标记为已读。
     *
     * @param userId 当前用户 ID
     * @return 实际更新（标记为已读）的通知条数
     */
    public int markAllRead(Long userId) {
        return notificationMapper.update(null, new LambdaUpdateWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(Notification::getIsRead, 0)
                .set(Notification::getIsRead, 1)
                .set(Notification::getReadAt, LocalDateTime.now()));
    }

    /**
     * 将通知实体转换为视图对象（已读标志转为布尔值）。
     *
     * @param n 通知实体
     * @return 通知视图
     */
    private NotificationView toView(Notification n) {
        return new NotificationView(n.getId(), n.getType(), n.getTitle(), n.getContent(), n.getBizId(),
                n.getIsRead() != null && n.getIsRead() == 1, n.getReadAt(), n.getCreatedAt());
    }
}
