package com.yilin.elderlycare.module.system.controller;

import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.system.dto.UserCreateRequest;
import com.yilin.elderlycare.module.system.dto.UserStatusRequest;
import com.yilin.elderlycare.module.system.dto.UserUpdateRequest;
import com.yilin.elderlycare.module.system.dto.UserVO;
import com.yilin.elderlycare.module.system.service.SysUserService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统用户管理接口
 */
@Tag(name = "用户管理", description = "系统账号分页查询、增删改与状态控制接口")
@RestController
@RequestMapping("/api/v1/system/users")
@RequiredArgsConstructor
public class SysUserController {

    private final SysUserService sysUserService;

    @Operation(summary = "分页查询用户列表")
    @PreAuthorize("hasAuthority('system:user:list')")
    @GetMapping
    public Result<PageResult<UserVO>> pageUsers(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String roleCode,
            @RequestParam(required = false) Long communityId,
            @AuthenticationPrincipal LoginUser loginUser) {
        long safePageNum = Math.max(1L, pageNum);
        long safePageSize = Math.min(100L, Math.max(1L, pageSize));
        return Result.success(sysUserService.pageUsers(
                safePageNum, safePageSize, keyword, status, roleCode, communityId, loginUser));
    }

    @Operation(summary = "查询用户详情")
    @PreAuthorize("hasAuthority('system:user:list')")
    @GetMapping("/{id}")
    public Result<UserVO> getUserDetail(@PathVariable Long id,
                                        @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(sysUserService.getUserDetail(id, loginUser));
    }

    @Operation(summary = "新增系统用户")
    @OperationLog(module = "用户管理", action = "新增用户")
    @PreAuthorize("hasAuthority('system:user:create')")
    @PostMapping
    public Result<Long> createUser(@Valid @RequestBody UserCreateRequest request,
                                   @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("创建用户成功", sysUserService.createUser(request, loginUser));
    }

    @Operation(summary = "更新系统用户信息及角色")
    @OperationLog(module = "用户管理", action = "修改用户")
    @PreAuthorize("hasAuthority('system:user:update')")
    @PutMapping("/{id}")
    public Result<Void> updateUser(@PathVariable Long id,
                                   @Valid @RequestBody UserUpdateRequest request,
                                   @AuthenticationPrincipal LoginUser loginUser) {
        sysUserService.updateUser(id, request, loginUser.getUserId(), loginUser);
        return Result.success("更新用户成功", null);
    }

    @Operation(summary = "启用或禁用用户账号")
    @OperationLog(module = "用户管理", action = "切换用户状态")
    @PreAuthorize("hasAuthority('system:user:update')")
    @PatchMapping("/{id}/status")
    public Result<Void> updateStatus(@PathVariable Long id,
                                     @Valid @RequestBody UserStatusRequest request,
                                     @AuthenticationPrincipal LoginUser loginUser) {
        sysUserService.updateStatus(id, request.getStatus(), loginUser.getUserId(), loginUser);
        return Result.success("状态更新成功", null);
    }

    @Operation(summary = "逻辑删除用户")
    @OperationLog(module = "用户管理", action = "删除用户")
    @PreAuthorize("hasAuthority('system:user:delete')")
    @DeleteMapping("/{id}")
    public Result<Void> deleteUser(@PathVariable Long id,
                                   @AuthenticationPrincipal LoginUser loginUser) {
        sysUserService.deleteUser(id, loginUser.getUserId(), loginUser);
        return Result.success("删除用户成功", null);
    }
}
