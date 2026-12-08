package com.yilin.elderlycare.module.staff.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 服务技能标签字典响应视图对象
 */
@Data
public class ServiceSkillVO {

    private Long id;
    private String skillCode;
    private String skillName;
    private String description;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
