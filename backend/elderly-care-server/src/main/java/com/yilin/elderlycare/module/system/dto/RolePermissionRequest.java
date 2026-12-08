package com.yilin.elderlycare.module.system.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 角色分配权限请求体
 */
@Data
public class RolePermissionRequest {

    @NotNull(message = "权限ID列表不能为 null")
    private List<Long> permissionIds;
}
