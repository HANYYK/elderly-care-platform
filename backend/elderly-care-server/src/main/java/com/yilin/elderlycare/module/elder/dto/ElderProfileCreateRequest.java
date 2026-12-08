package com.yilin.elderlycare.module.elder.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 新增老人档案请求体
 */
@Data
public class ElderProfileCreateRequest {

    @Size(max = 32, message = "档案编号不能超过32个字符")
    @Pattern(regexp = "^$|^[A-Za-z0-9_-]+$", message = "档案编号仅支持字母、数字、下划线或短横线")
    private String elderCode;

    private Long userId;

    private Long communityId;

    @NotBlank(message = "老人姓名不能为空")
    @Size(max = 50, message = "老人姓名不能超过50个字符")
    private String name;

    @NotNull(message = "性别不能为空")
    @Min(value = 1, message = "性别取值非法")
    @Max(value = 2, message = "性别取值非法")
    private Integer gender;

    private LocalDate birthDate;

    @Size(max = 32, message = "脱敏证件号不能超过32个字符")
    private String idCardMasked;

    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "联系电话格式不正确")
    private String phone;

    @NotBlank(message = "居住详细地址不能为空")
    @Size(max = 255, message = "居住详细地址不能超过255个字符")
    private String address;

    @NotBlank(message = "居住情况不能为空")
    private String livingStatus;

    @NotBlank(message = "照护等级不能为空")
    private String careLevel;

    @Size(max = 255, message = "照护关注标签不能超过255个字符")
    private String healthTags;

    @Size(max = 50, message = "紧急联系人姓名不能超过50个字符")
    private String emergencyContactName;

    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "紧急联系人电话格式不正确")
    private String emergencyContactPhone;

    @Min(value = 0, message = "档案状态取值非法")
    @Max(value = 1, message = "档案状态取值非法")
    private Integer status = 1;
}
