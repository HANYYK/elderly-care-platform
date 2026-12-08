package com.yilin.elderlycare.module.system.dto;

import lombok.Data;

/**
 * 权限字典展示对象
 */
@Data
public class PermissionVO {

    private Long id;
    private Long parentId;
    private String permCode;
    private String permName;
    private String permType;
    private String routePath;
    private Integer sortOrder;
    private Integer status;
}
