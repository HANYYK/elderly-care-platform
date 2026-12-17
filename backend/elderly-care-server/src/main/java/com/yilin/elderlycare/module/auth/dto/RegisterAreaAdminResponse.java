package com.yilin.elderlycare.module.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 区域管理员自助注册响应对象（不签发 Token，注册后跳转登录）
 */
@Data
@AllArgsConstructor
public class RegisterAreaAdminResponse {

    private Long userId;
    private Long communityId;
}
