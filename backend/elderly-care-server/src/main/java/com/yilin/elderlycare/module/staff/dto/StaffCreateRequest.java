package com.yilin.elderlycare.module.staff.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增服务人员档案请求体（综合评分由系统初始化为 5.00，不接收前端传入）
 */
@Data
public class StaffCreateRequest {

    private Long userId;

    private Long communityId;

    @NotBlank(message = "姓名不能为空")
    @Size(max = 50, message = "姓名长度不能超过50个字符")
    private String staffName;

    @NotBlank(message = "联系电话不能为空")
    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "联系电话必须为11位有效手机号")
    private String phone;

    @Min(value = 1, message = "性别取值非法")
    @Max(value = 2, message = "性别取值非法")
    private Integer gender = 2;

    @Size(max = 50, message = "岗位名称不能超过50个字符")
    private String jobTitle = "社区养老护理员";

    @Min(value = 0, message = "从业年限不能小于0")
    @Max(value = 60, message = "从业年限不能超过60")
    private Integer workYears = 1;

    private String serviceStatus = "ACTIVE";
}
