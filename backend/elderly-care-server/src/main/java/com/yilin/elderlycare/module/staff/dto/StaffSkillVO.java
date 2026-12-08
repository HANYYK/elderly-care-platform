package com.yilin.elderlycare.module.staff.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

/**
 * 人员已持有技能展示视图对象
 */
@Data
public class StaffSkillVO {

    /** 归属服务人员ID（用于批量分组组装，不返回给前端） */
    @JsonIgnore
    private Long staffId;

    /** 技能ID */
    private Long skillId;

    /** 技能编码 */
    private String skillCode;

    /** 技能名称 */
    private String skillName;

    /** 技能熟练度/证书级别 */
    private String certLevel;
}
