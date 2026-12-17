package com.yilin.elderlycare.module.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增角色请求体
 */
@Data
public class RoleCreateRequest {

    @NotBlank(message = "角色编码不能为空")
    @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,31}$", message = "角色编码须为大写字母开头，仅含大写字母、数字和下划线")
    private String roleCode;

    @NotBlank(message = "角色名称不能为空")
    @Size(max = 50, message = "角色名称不能超过50个字符")
    private String roleName;

    @NotBlank(message = "数据范围不能为空")
    @Pattern(regexp = "^(ALL|COMMUNITY|COMMUNITY_SET|SELF|FAMILY_ELDER)$", message = "数据范围仅支持 ALL/COMMUNITY/COMMUNITY_SET/SELF/FAMILY_ELDER")
    private String dataScope;

    @Size(max = 255, message = "角色描述不能超过255个字符")
    private String description;
}
