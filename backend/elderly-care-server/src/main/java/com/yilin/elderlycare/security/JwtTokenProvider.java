package com.yilin.elderlycare.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.UUID;

/**
 * 基于 JJWT 0.12.6 的令牌签发与解析工具
 */
@Component
@RequiredArgsConstructor
public class JwtTokenProvider {

    private static final String DEV_FALLBACK_SECRET = "YiLinCloudElderlyCarePlatformJwtSecretKey2026ForStage1DevOnly!";

    private final JwtProperties jwtProperties;
    private final Environment environment;
    private SecretKey secretKey;

    @PostConstruct
    public void init() {
        String secret = jwtProperties.getSecret();
        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (isProd) {
            if (!StringUtils.hasText(secret) || DEV_FALLBACK_SECRET.equals(secret.trim())) {
                throw new IllegalStateException("生产环境禁止使用默认或空 JWT_SECRET，请通过环境变量配置高强度密钥");
            }
            if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
                throw new IllegalStateException("生产环境 JWT_SECRET 字节长度必须不少于 32 字节");
            }
        }
        if (!StringUtils.hasText(secret)) {
            throw new IllegalStateException("JWT 密钥未配置");
        }
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
    }

    /**
     * 为已认证用户生成 JWT 令牌
     */
    public String generateToken(LoginUser loginUser) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(jwtProperties.getExpirationSeconds());
        int tokenVersion = loginUser.getTokenVersion() != null ? loginUser.getTokenVersion() : 0;
        return Jwts.builder()
                .id(UUID.randomUUID().toString().replace("-", ""))
                .subject(loginUser.getUsername())
                .claim("uid", loginUser.getUserId())
                .claim("roles", loginUser.getRoles())
                .claim("tv", tokenVersion)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(secretKey)
                .compact();
    }

    /**
     * 解析并校验 JWT 令牌，签名无效或已过期将抛出 JwtException
     */
    public Claims parseClaims(String token) throws JwtException {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public int getTokenVersion(Claims claims) {
        Object tv = claims.get("tv");
        if (tv instanceof Number num) {
            return num.intValue();
        }
        return 0;
    }
}
