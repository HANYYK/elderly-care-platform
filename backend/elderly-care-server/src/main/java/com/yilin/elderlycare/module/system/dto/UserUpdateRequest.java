package com.yilin.elderlycare.module.system.dto;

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

    private Integer gender = 0;

    private Long communityId;

    @NotBlank(message = "账号业务类型不能为空")
    private String userType;

    private Integer status = 1;

    /**
     * 可选：非空时重置密码
     */
    @Size(min = 6, max = 32, message = "密码长度需在6到32个字符之间")
    private String password;

    @NotEmpty(message = "请至少保留一个角色")
    private List<Long> roleIds;
}
