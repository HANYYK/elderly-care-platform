package com.yilin.elderlycare.module.serviceitem.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 社区养老服务项目实体
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("service_item")
public class ServiceItem extends BaseEntity {
    private String minimumLevel;


    private Long communityId;
    private String itemCode;
    private String itemName;
    private String category;
    private String requiredSkillCode;
    private Integer durationMinutes;
    private BigDecimal price;
    private Integer subsidyEligible;
    private String description;
    private Integer status;
}
