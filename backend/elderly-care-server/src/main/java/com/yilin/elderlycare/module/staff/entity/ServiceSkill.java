package com.yilin.elderlycare.module.staff.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 服务人员技能标签字典实体
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("service_skill")
public class ServiceSkill extends BaseEntity {

    /** 技能唯一编码 */
    private String skillCode;

    /** 技能名称 */
    private String skillName;

    /** 技能描述与资质要求 */
    private String description;

    /** 启用状态：1-启用，0-停用 */
    private Integer status;
}
