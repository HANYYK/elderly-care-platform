package com.yilin.elderlycare.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.system.dto.NotificationQueryRequest;
import com.yilin.elderlycare.module.system.dto.NotificationVO;
import com.yilin.elderlycare.module.system.entity.SysNotification;
import com.yilin.elderlycare.module.system.mapper.SysNotificationMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 站内通知查询与标记已读业务服务（严格按当前登录用户隔离，禁止越权读写他人消息）
 */
@Service
@RequiredArgsConstructor
public class SysNotificationService {

    private static final Map<String, String> NOTIFY_TYPE_LABELS = Map.of(
            "ORDER", "订单通知",
            "DISPATCH", "派单提醒",
            "EMERGENCY", "应急预警",
            "SYSTEM", "系统通知"
    );

    private final SysNotificationMapper sysNotificationMapper;

    /**
     * 分页查询当前登录用户的站内通知（未读优先，其次按创建时间倒序）
     */
    public PageResult<NotificationVO> pageMyNotifications(NotificationQueryRequest query, LoginUser loginUser) {
        Long userId = requireUserId(loginUser);
        long safePageNum = Math.max(1L, query.getPageNum());
        long safePageSize = Math.min(100L, Math.max(1L, query.getPageSize()));

        LambdaQueryWrapper<SysNotification> wrapper = new LambdaQueryWrapper<SysNotification>()
                .eq(SysNotification::getReceiverUserId, userId);

        if (query.getIsRead() != null) {
            if (query.getIsRead() != 0 && query.getIsRead() != 1) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "已读筛选参数仅支持 0 或 1");
            }
            wrapper.eq(SysNotification::getIsRead, query.getIsRead());
        }

        if (StringUtils.hasText(query.getNotifyType())) {
            String type = query.getNotifyType().trim();
            if (!NOTIFY_TYPE_LABELS.containsKey(type)) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "不支持的通知类型筛选值");
            }
            wrapper.eq(SysNotification::getNotifyType, type);
        }

        wrapper.orderByAsc(SysNotification::getIsRead)
                .orderByDesc(SysNotification::getCreateTime)
                .orderByDesc(SysNotification::getId);

        Page<SysNotification> page = sysNotificationMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<NotificationVO> records = page.getRecords().stream().map(this::toVO).toList();
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), records);
    }

    /**
     * 查询当前登录用户的未读通知条数
     */
    public long countMyUnread(LoginUser loginUser) {
        Long userId = requireUserId(loginUser);
        Long count = sysNotificationMapper.selectCount(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getReceiverUserId, userId)
                        .eq(SysNotification::getIsRead, 0));
        return count != null ? count : 0L;
    }

    /**
     * 标记单条站内通知为已读（幂等，严格校验归属当前登录用户）
     */
    @Transactional(rollbackFor = Exception.class)
    public NotificationVO markAsRead(Long id, LoginUser loginUser) {
        Long userId = requireUserId(loginUser);
        SysNotification entity = sysNotificationMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "站内通知记录不存在");
        }
        if (!Objects.equals(entity.getReceiverUserId(), userId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权操作他人的站内通知");
        }

        // 已读时幂等返回，保留原有阅读时间不覆盖；秒级截断确保与 MySQL DATETIME 精度完全一致
        if (!Integer.valueOf(1).equals(entity.getIsRead())) {
            entity.setIsRead(1);
            entity.setReadTime(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
            sysNotificationMapper.updateById(entity);
        }
        return toVO(entity);
    }

    /**
     * 一键将当前登录用户的全部未读通知标记为已读
     */
    @Transactional(rollbackFor = Exception.class)
    public int markAllAsRead(LoginUser loginUser) {
        Long userId = requireUserId(loginUser);
        return sysNotificationMapper.markAllReadByReceiver(userId, LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
    }

    private Long requireUserId(LoginUser loginUser) {
        if (loginUser == null || loginUser.getUserId() == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "请先登录");
        }
        return loginUser.getUserId();
    }

    private NotificationVO toVO(SysNotification entity) {
        return NotificationVO.builder()
                .id(entity.getId())
                .notifyType(entity.getNotifyType())
                .notifyTypeLabel(NOTIFY_TYPE_LABELS.getOrDefault(entity.getNotifyType(), entity.getNotifyType()))
                .title(entity.getTitle())
                .content(entity.getContent())
                .bizId(entity.getBizId())
                .isRead(entity.getIsRead())
                .readTime(entity.getReadTime())
                .createTime(entity.getCreateTime())
                .build();
    }
}
