package com.yilin.elderlycare.module.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改角色请求体
 */
@Data
public class RoleUpdateRequest {

    @NotBlank(message = "角色名称不能为空")
    @Size(max = 50, message = "角色名称不能超过50个字符")
    private String roleName;

    @NotBlank(message = "数据范围不能为空")
    private String dataScope;

    @Size(max = 255, message = "角色描述不能超过255个字符")
    private String description;

    private Integer status = 1;
}
