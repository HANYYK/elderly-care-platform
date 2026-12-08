package com.yilin.elderlycare.security;

import java.time.Instant;

/**
 * JWT 吊销黑名单服务接口（一期使用内存实现，后续可直接切换 Redis 实现）
 */
public interface TokenBlacklistService {

    /**
     * 将令牌 ID 加入黑名单直至过期时间
     */
    void revoke(String jti, Instant expiresAt);

    /**
     * 判断令牌 ID 是否已被吊销
     */
    boolean isRevoked(String jti);
}
