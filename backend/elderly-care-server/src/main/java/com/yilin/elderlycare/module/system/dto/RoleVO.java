package com.yilin.elderlycare.module.system.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 角色展示对象
 */
@Data
public class RoleVO {

    private Long id;
    private String roleCode;
    private String roleName;
    private String dataScope;
    private String description;
    private Integer isBuiltin;
    private Integer status;
    private long userCount;
    private List<Long> permissionIds;
    private LocalDateTime createTime;
}
