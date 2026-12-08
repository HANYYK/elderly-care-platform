package com.yilin.elderlycare.module.staff.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改服务技能标签请求体
 */
@Data
public class ServiceSkillUpdateRequest {

    @Pattern(regexp = "^[A-Za-z0-9_]{2,32}$", message = "技能编码仅支持2-32位字母、数字或下划线")
    private String skillCode;

    @NotBlank(message = "技能名称不能为空")
    @Size(max = 64, message = "技能名称不能超过64个字符")
    private String skillName;

    @Size(max = 255, message = "技能描述不能超过255个字符")
    private String description;

    @NotNull(message = "状态不能为空")
    @Min(value = 0, message = "状态取值非法")
    @Max(value = 1, message = "状态取值非法")
    private Integer status;
}
