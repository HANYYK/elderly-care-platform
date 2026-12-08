package com.yilin.elderlycare.module.system.controller;

import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.module.system.dto.PermissionVO;
import com.yilin.elderlycare.module.system.service.SysRoleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 权限字典查询接口
 */
@Tag(name = "权限字典", description = "菜单与接口权限字典查询")
@RestController
@RequestMapping("/api/v1/system/permissions")
@RequiredArgsConstructor
public class SysPermissionController {

    private final SysRoleService sysRoleService;

    @Operation(summary = "获取全部权限字典列表")
    @PreAuthorize("hasAnyAuthority('system:permission:view', 'system:role:list')")
    @GetMapping
    public Result<List<PermissionVO>> listPermissions() {
        return Result.success(sysRoleService.listPermissions());
    }
}
