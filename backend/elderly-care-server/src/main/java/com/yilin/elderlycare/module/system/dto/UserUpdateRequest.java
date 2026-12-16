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
 * 修改用户请求体
 */
@Data
public class UserUpdateRequest {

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

    /**
     * 可选：非空时重置密码
     */
    @Size(max = 32, message = "密码长度不能超过32个字符")
    @Pattern(regexp = "^(?:|(?=.*[A-Za-z])(?=.*\\d)\\S{8,32})$", message = "重置密码需为8-32位且同时包含字母和数字")
    private String password;

    @NotEmpty(message = "请至少保留一个角色")
    private List<Long> roleIds;
}
