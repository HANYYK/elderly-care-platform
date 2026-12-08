package com.yilin.elderlycare.module.staff.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 服务人员与技能关联实体（仅包含主键、关联外键、证书级别与创建时间，不继承 BaseEntity）
 */
@Data
@TableName("staff_skill_rel")
public class StaffSkillRel {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 服务人员ID */
    private Long staffId;

    /** 技能标签ID */
    private Long skillId;

    /** 技能熟练度/证书级别（默认 STANDARD） */
    private String certLevel;

    /** 创建时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
