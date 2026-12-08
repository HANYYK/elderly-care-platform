package com.yilin.elderlycare.module.staff.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 人员分配技能明细项
 */
@Data
public class StaffSkillItemRequest {

    @NotNull(message = "技能ID不能为空")
    private Long skillId;

    @Size(max = 32, message = "证书/熟练度级别长度不能超过32个字符")
    private String certLevel;
}
