package com.yilin.elderlycare.module.auth.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 登录成功响应
 */
@Data
@Builder
public class LoginResponse {

    private String token;
    private String tokenType;
    private long expiresIn;
    private UserProfileResponse user;
}
