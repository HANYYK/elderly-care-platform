package com.yilin.elderlycare.module.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 算术人机校验码响应对象
 */
@Data
@AllArgsConstructor
public class CaptchaResponse {

    private String captchaId;
    private String question;
}
