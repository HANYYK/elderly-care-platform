package com.yilin.elderlycare.module.system.controller;

import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.system.dto.NotificationQueryRequest;
import com.yilin.elderlycare.module.system.dto.NotificationVO;
import com.yilin.elderlycare.module.system.service.SysNotificationService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 站内通知读取与标记已读接口
 */
@Tag(name = "站内通知管理", description = "当前用户站内消息分页查询、未读计数及标记已读接口")
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class SysNotificationController {

    private final SysNotificationService sysNotificationService;

    @Operation(summary = "分页查询当前用户的站内通知列表（未读优先）")
    @PreAuthorize("hasAuthority('notification:view')")
    @GetMapping
    public Result<PageResult<NotificationVO>> pageMyNotifications(NotificationQueryRequest query,
                                                                  @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(sysNotificationService.pageMyNotifications(query, loginUser));
    }

    @Operation(summary = "查询当前用户的未读通知数量")
    @PreAuthorize("hasAuthority('notification:view')")
    @GetMapping("/unread-count")
    public Result<Long> countMyUnread(@AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(sysNotificationService.countMyUnread(loginUser));
    }

    @Operation(summary = "标记单条站内通知为已读")
    @OperationLog(module = "站内通知", action = "标记通知已读")
    @PreAuthorize("hasAuthority('notification:view')")
    @PutMapping("/{id}/read")
    public Result<NotificationVO> markAsRead(@PathVariable Long id,
                                             @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("已标记为已读", sysNotificationService.markAsRead(id, loginUser));
    }

    @Operation(summary = "一键标记当前用户全部未读通知为已读")
    @OperationLog(module = "站内通知", action = "全部通知标记已读")
    @PreAuthorize("hasAuthority('notification:view')")
    @PutMapping("/read-all")
    public Result<Integer> markAllAsRead(@AuthenticationPrincipal LoginUser loginUser) {
        int updated = sysNotificationService.markAllAsRead(loginUser);
        return Result.success("已全部标记为已读", updated);
    }
}
