package com.yilin.elderlycare.module.system.controller;

import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.system.dto.RoleCreateRequest;
import com.yilin.elderlycare.module.system.dto.RolePermissionRequest;
import com.yilin.elderlycare.module.system.dto.RoleUpdateRequest;
import com.yilin.elderlycare.module.system.dto.RoleVO;
import com.yilin.elderlycare.module.system.service.SysRoleService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 系统角色管理接口
 */
@Tag(name = "角色管理", description = "角色查询、维护及权限分配接口")
@RestController
@RequestMapping("/api/v1/system/roles")
@RequiredArgsConstructor
public class SysRoleController {

    private final SysRoleService sysRoleService;

    @Operation(summary = "查询角色列表及关联权限ID")
    @PreAuthorize("hasAnyAuthority('system:role:list', 'system:user:list')")
    @GetMapping
    public Result<List<RoleVO>> listRoles(@AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(sysRoleService.listRoles(loginUser));
    }

    @Operation(summary = "新增自定义角色")
    @OperationLog(module = "角色管理", action = "新增角色")
    @PreAuthorize("hasAuthority('system:role:create')")
    @PostMapping
    public Result<Long> createRole(@Valid @RequestBody RoleCreateRequest request) {
        return Result.success("创建角色成功", sysRoleService.createRole(request));
    }

    @Operation(summary = "修改角色信息")
    @OperationLog(module = "角色管理", action = "修改角色")
    @PreAuthorize("hasAuthority('system:role:update')")
    @PutMapping("/{id}")
    public Result<Void> updateRole(@PathVariable Long id,
                                   @Valid @RequestBody RoleUpdateRequest request) {
        sysRoleService.updateRole(id, request);
        return Result.success("更新角色成功", null);
    }

    @Operation(summary = "为角色分配权限集合")
    @OperationLog(module = "角色管理", action = "分配角色权限")
    @PreAuthorize("hasAuthority('system:role:assign')")
    @PutMapping("/{id}/permissions")
    public Result<Void> assignPermissions(@PathVariable Long id,
                                          @Valid @RequestBody RolePermissionRequest request,
                                          @AuthenticationPrincipal LoginUser loginUser) {
        sysRoleService.assignPermissions(id, request.getPermissionIds(), loginUser);
        return Result.success("权限分配成功", null);
    }

    @Operation(summary = "逻辑删除自定义角色")
    @OperationLog(module = "角色管理", action = "删除角色")
    @PreAuthorize("hasAuthority('system:role:delete')")
    @DeleteMapping("/{id}")
    public Result<Void> deleteRole(@PathVariable Long id) {
        sysRoleService.deleteRole(id);
        return Result.success("删除角色成功", null);
    }
}
