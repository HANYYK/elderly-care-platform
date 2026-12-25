package com.yilin.elderlycare.module.serviceitem.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 服务项目展示对象
 */
@Data
public class ServiceItemVO {
    private String minimumLevel;


    private Long id;
    private Long communityId;
    private String communityName;
    private String itemCode;
    private String itemName;
    private String category;
    private String requiredSkillCode;
    private String skillName;
    private Integer durationMinutes;
    private BigDecimal price;
    private Integer subsidyEligible;
    private String description;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
