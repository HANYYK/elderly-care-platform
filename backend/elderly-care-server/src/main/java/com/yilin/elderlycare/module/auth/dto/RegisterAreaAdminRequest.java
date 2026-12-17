package com.yilin.elderlycare.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 区域管理员公开自助注册请求体（注册同时创建并绑定首个社区）
 */
@Data
public class RegisterAreaAdminRequest {

    @NotBlank(message = "登录账号不能为空")
    @Size(min = 3, max = 50, message = "登录账号长度需在3到50个字符之间")
    @Pattern(regexp = "^[a-zA-Z0-9_.-]+$", message = "登录账号仅支持字母、数字及_.-符号")
    private String username;

    @NotBlank(message = "登录密码不能为空")
    @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d)\\S{8,32}$", message = "登录密码需为8-32位且同时包含字母和数字")
    private String password;

    @NotBlank(message = "真实姓名不能为空")
    @Size(max = 50, message = "真实姓名长度不能超过50个字符")
    private String realName;

    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    @NotBlank(message = "社区名称不能为空")
    @Size(min = 2, max = 50, message = "社区名称长度需在2到50个字符之间")
    private String communityName;

    @NotBlank(message = "验证码标识不能为空")
    private String captchaId;

    @NotBlank(message = "验证码答案不能为空")
    private String captchaAnswer;
}
