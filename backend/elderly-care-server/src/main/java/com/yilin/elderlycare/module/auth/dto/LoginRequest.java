package com.yilin.elderlycare.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 登录请求体
 */
@Data
public class LoginRequest {

    @NotBlank(message = "登录账号不能为空")
    private String username;

    @NotBlank(message = "登录密码不能为空")
    @Size(max = 64, message = "登录密码长度不能超过64个字符")
    private String password;
}
