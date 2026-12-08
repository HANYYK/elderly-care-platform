package com.yilin.elderlycare.module.staff.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 全量替换服务人员技能请求体
 */
@Data
public class StaffSkillReplaceRequest {

    @NotNull(message = "技能列表不能为空")
    @Valid
    private List<StaffSkillItemRequest> skills;
}
