package com.yilin.elderlycare.module.system.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 新增用户请求体
 */
@Data
public class UserCreateRequest {

    @NotBlank(message = "登录账号不能为空")
    @Size(min = 3, max = 50, message = "登录账号长度需在3到50个字符之间")
    @Pattern(regexp = "^[a-zA-Z0-9_.-]+$", message = "登录账号仅支持字母、数字及 _ . -")
    private String username;

    @NotBlank(message = "初始密码不能为空")
    @Size(min = 8, max = 32, message = "密码长度需在8到32个字符之间")
    @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d)\\S{8,32}$", message = "密码需为8-32位且同时包含字母和数字")
    private String password;

    @NotBlank(message = "姓名不能为空")
    @Size(max = 50, message = "姓名不能超过50个字符")
    private String realName;

    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    @Min(value = 0, message = "性别参数非法")
    @Max(value = 2, message = "性别参数非法")
    private Integer gender = 0;

    private Long communityId;

    @NotBlank(message = "账号业务类型不能为空")
    private String userType;

    @Min(value = 0, message = "状态参数非法")
    @Max(value = 1, message = "状态参数非法")
    private Integer status = 1;

    @NotEmpty(message = "请至少分配一个角色")
    private List<Long> roleIds;
}
