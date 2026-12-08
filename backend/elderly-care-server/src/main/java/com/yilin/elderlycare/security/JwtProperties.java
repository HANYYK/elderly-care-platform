package com.yilin.elderlycare.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * JWT 认证配置属性
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.jwt")
public class JwtProperties {

    /**
     * HS256 签名密钥（长度需 >= 32 字节）
     */
    private String secret;

    /**
     * 令牌有效期（秒）
     */
    private long expirationSeconds = 7200;
}
