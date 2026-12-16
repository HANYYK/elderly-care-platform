package com.yilin.elderlycare.module.auth.service;

import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.auth.dto.ChangePasswordRequest;
import com.yilin.elderlycare.module.auth.dto.LoginRequest;
import com.yilin.elderlycare.module.auth.dto.LoginResponse;
import com.yilin.elderlycare.module.auth.dto.UpdateProfileRequest;
import com.yilin.elderlycare.module.auth.dto.UserProfileResponse;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.security.JwtProperties;
import com.yilin.elderlycare.security.JwtTokenProvider;
import com.yilin.elderlycare.security.LoginRateLimiter;
import com.yilin.elderlycare.security.LoginUser;
import com.yilin.elderlycare.security.TokenBlacklistService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.regex.Pattern;

/**
 * 认证业务服务：登录签发 JWT、退出吊销令牌、获取当前用户资料及自助改密改资料
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final Pattern PASSWORD_STRENGTH_PATTERN = Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d)\\S{8,32}$");
    private static final String INITIAL_PASSWORD = "Yilin@2026";

    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider jwtTokenProvider;
    private final JwtProperties jwtProperties;
    private final TokenBlacklistService tokenBlacklistService;
    private final SysUserMapper sysUserMapper;
    private final PasswordEncoder passwordEncoder;
    private final LoginRateLimiter loginRateLimiter;

    public LoginResponse login(LoginRequest request) {
        return login(request, null);
    }

    public LoginResponse login(LoginRequest request, String clientIp) {
        String username = request.getUsername().trim();
        loginRateLimiter.checkAllowed(username, clientIp);

        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(username, request.getPassword()));
        } catch (AuthenticationException ex) {
            loginRateLimiter.recordFailure(username, clientIp);
            throw ex;
        }
        loginRateLimiter.clearOnSuccess(username, clientIp);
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

    public void changePassword(LoginUser loginUser, ChangePasswordRequest request, String bearerToken) {
        if (loginUser == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED);
        }
        SysUser user = sysUserMapper.selectById(loginUser.getUserId());
        if (user == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED);
        }

        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "两次输入的新密码不一致");
        }
        if (!passwordEncoder.matches(request.getOldPassword(), user.getPasswordHash())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "原密码不正确");
        }
        if (!PASSWORD_STRENGTH_PATTERN.matcher(request.getNewPassword()).matches()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "新密码需为8-32位且同时包含字母和数字");
        }
        if (passwordEncoder.matches(request.getNewPassword(), user.getPasswordHash())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "新密码不能与原密码相同");
        }
        if (INITIAL_PASSWORD.equals(request.getNewPassword())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "新密码不能与系统初始口令相同");
        }

        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        update.setTokenVersion((user.getTokenVersion() != null ? user.getTokenVersion() : 0) + 1);
        sysUserMapper.updateById(update);

        // 改密后立即吊销当前会话令牌，强制使用新口令重新登录
        revokeTokenSilently(bearerToken);
        SecurityContextHolder.clearContext();
    }

    public UserProfileResponse updateProfile(LoginUser loginUser, UpdateProfileRequest request) {
        if (loginUser == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED);
        }
        SysUser user = sysUserMapper.selectById(loginUser.getUserId());
        if (user == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED);
        }

        // 仅允许自助更新真实姓名和联系电话，忽略其他越权字段
        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setRealName(request.getRealName().trim());
        update.setPhone(request.getPhone().trim());
        sysUserMapper.updateById(update);

        return getCurrentUserProfile();
    }

    private void revokeTokenSilently(String token) {
        if (!StringUtils.hasText(token)) {
            return;
        }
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

    private UserProfileResponse toProfile(LoginUser loginUser) {
        // 查询最新数据库记录，确保个人资料修改及最近登录时间实时反映
        SysUser freshUser = sysUserMapper.selectById(loginUser.getUserId());
        String realName = freshUser != null ? freshUser.getRealName() : loginUser.getRealName();
        String phone = freshUser != null ? freshUser.getPhone() : loginUser.getPhone();
        LocalDateTime lastLoginTime = freshUser != null ? freshUser.getLastLoginTime() : null;

        return UserProfileResponse.builder()
                .id(loginUser.getUserId())
                .username(loginUser.getUsername())
                .realName(realName)
                .phone(phone)
                .communityId(loginUser.getCommunityId())
                .communityName(loginUser.getCommunityName())
                .userType(loginUser.getUserType())
                .lastLoginTime(lastLoginTime)
                .roles(loginUser.getRoles())
                .permissions(loginUser.getPermissions())
                .build();
    }
}
