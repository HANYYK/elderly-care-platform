package com.yilin.elderlycare.module.auth.service;

import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.auth.dto.LoginRequest;
import com.yilin.elderlycare.module.auth.dto.LoginResponse;
import com.yilin.elderlycare.module.auth.dto.UserProfileResponse;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.security.JwtProperties;
import com.yilin.elderlycare.security.JwtTokenProvider;
import com.yilin.elderlycare.security.LoginUser;
import com.yilin.elderlycare.security.TokenBlacklistService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * 认证业务服务：登录签发 JWT、退出吊销令牌、获取当前用户资料
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider jwtTokenProvider;
    private final JwtProperties jwtProperties;
    private final TokenBlacklistService tokenBlacklistService;
    private final SysUserMapper sysUserMapper;

    public LoginResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.getUsername().trim(), request.getPassword()));
        SecurityContextHolder.getContext().setAuthentication(authentication);

        LoginUser loginUser = (LoginUser) authentication.getPrincipal();

        // 更新最近登录时间
        SysUser update = new SysUser();
        update.setId(loginUser.getUserId());
        update.setLastLoginTime(LocalDateTime.now());
        sysUserMapper.updateById(update);

        String token = jwtTokenProvider.generateToken(loginUser);
        return LoginResponse.builder()
                .token(token)
                .tokenType("Bearer")
                .expiresIn(jwtProperties.getExpirationSeconds())
                .user(toProfile(loginUser))
                .build();
    }

    public void logout(String token) {
        if (StringUtils.hasText(token)) {
            try {
                Claims claims = jwtTokenProvider.parseClaims(token);
                Instant expiresAt = claims.getExpiration() != null
                        ? claims.getExpiration().toInstant()
                        : Instant.now().plusSeconds(jwtProperties.getExpirationSeconds());
                tokenBlacklistService.revoke(claims.getId(), expiresAt);
            } catch (JwtException ignored) {
                // 已过期或格式非法令牌无需额外处理
            }
        }
        SecurityContextHolder.clearContext();
    }

    public UserProfileResponse getCurrentUserProfile() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof LoginUser loginUser)) {
            throw new BusinessException(ResultCode.UNAUTHORIZED);
        }
        return toProfile(loginUser);
    }

    private UserProfileResponse toProfile(LoginUser loginUser) {
        return UserProfileResponse.builder()
                .id(loginUser.getUserId())
                .username(loginUser.getUsername())
                .realName(loginUser.getRealName())
                .phone(loginUser.getPhone())
                .communityId(loginUser.getCommunityId())
                .communityName(loginUser.getCommunityName())
                .userType(loginUser.getUserType())
                .roles(loginUser.getRoles())
                .permissions(loginUser.getPermissions())
                .build();
    }
}
