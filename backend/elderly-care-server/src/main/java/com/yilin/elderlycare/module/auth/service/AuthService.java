package com.yilin.elderlycare.module.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.auth.dto.ChangePasswordRequest;
import com.yilin.elderlycare.module.auth.dto.LoginRequest;
import com.yilin.elderlycare.module.auth.dto.LoginResponse;
import com.yilin.elderlycare.module.auth.dto.RegisterAreaAdminRequest;
import com.yilin.elderlycare.module.auth.dto.RegisterAreaAdminResponse;
import com.yilin.elderlycare.module.auth.dto.UpdateProfileRequest;
import com.yilin.elderlycare.module.auth.dto.UserProfileResponse;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.mapper.ElderProfileMapper;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysRole;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.entity.SysUserCommunity;
import com.yilin.elderlycare.module.system.entity.SysUserRole;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysRoleMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserCommunityMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserRoleMapper;
import com.yilin.elderlycare.security.JwtProperties;
import com.yilin.elderlycare.security.JwtTokenProvider;
import com.yilin.elderlycare.security.LoginRateLimiter;
import com.yilin.elderlycare.security.LoginUser;
import com.yilin.elderlycare.security.RegisterRateLimiter;
import com.yilin.elderlycare.security.TokenBlacklistService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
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
    private final SysUserCommunityMapper sysUserCommunityMapper;
    private final CommunityInfoMapper communityInfoMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final PasswordEncoder passwordEncoder;
    private final LoginRateLimiter loginRateLimiter;
    private final RegisterRateLimiter registerRateLimiter;
    private final CaptchaService captchaService;
    private final ServiceStaffMapper serviceStaffMapper;
    private final ElderProfileMapper elderProfileMapper;

    @Transactional(rollbackFor = Exception.class)
    public RegisterAreaAdminResponse registerAreaAdmin(RegisterAreaAdminRequest request, String clientIp) {
        registerRateLimiter.checkAndRecord(clientIp);
        captchaService.verifyAndConsume(request.getCaptchaId(), request.getCaptchaAnswer());

        String username = request.getUsername().trim();
        String realName = request.getRealName().trim();
        String communityName = request.getCommunityName().trim();
        String phone = StringUtils.hasText(request.getPhone()) ? request.getPhone().trim() : null;

        if (communityName.length() < 2 || communityName.length() > 50) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "社区名称长度需在2到50个字符之间");
        }
        if (!PASSWORD_STRENGTH_PATTERN.matcher(request.getPassword()).matches()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "登录密码需为8-32位且同时包含字母和数字");
        }

        Long usernameCount = sysUserMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (usernameCount != null && usernameCount > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该账号名不可用");
        }

        Long communityCount = communityInfoMapper.selectCount(
                new LambdaQueryWrapper<CommunityInfo>().eq(CommunityInfo::getCommunityName, communityName));
        if (communityCount != null && communityCount > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "社区名称已存在");
        }

        CommunityInfo community = new CommunityInfo();
        community.setCommunityCode("COMM_" + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT));
        community.setCommunityName(communityName);
        community.setProvince("");
        community.setCity("");
        community.setDistrict("");
        community.setAddress("");
        community.setContactName(realName);
        community.setContactPhone(phone != null ? phone : "");
        community.setStatus(1);
        communityInfoMapper.insert(community);

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setRealName(realName);
        user.setPhone(phone);
        user.setGender(0);
        user.setCommunityId(null);
        user.setUserType(RoleCode.AREA_ADMIN);
        user.setStatus(1);
        user.setTokenVersion(0);
        try {
            sysUserMapper.insert(user);
        } catch (DuplicateKeyException ex) {
            // 逻辑删除的历史同名账号仍占用 uk_sys_user_username 唯一索引
            throw new BusinessException(ResultCode.CONFLICT, "该账号名不可用");
        }

        SysRole areaAdminRole = sysRoleMapper.selectOne(
                new LambdaQueryWrapper<SysRole>()
                        .eq(SysRole::getRoleCode, RoleCode.AREA_ADMIN)
                        .last("LIMIT 1"));
        if (areaAdminRole == null) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "系统内置区域管理员角色缺失");
        }
        SysUserRole userRole = new SysUserRole();
        userRole.setUserId(user.getId());
        userRole.setRoleId(areaAdminRole.getId());
        userRole.setCreateTime(LocalDateTime.now());
        sysUserRoleMapper.insert(userRole);

        SysUserCommunity userCommunity = new SysUserCommunity();
        userCommunity.setUserId(user.getId());
        userCommunity.setCommunityId(community.getId());
        sysUserCommunityMapper.insert(userCommunity);

        return new RegisterAreaAdminResponse(user.getId(), community.getId());
    }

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

    @Transactional(rollbackFor = Exception.class)
    public UserProfileResponse updateProfile(LoginUser loginUser, UpdateProfileRequest request) {
        if (loginUser == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED);
        }
        SysUser user = sysUserMapper.selectById(loginUser.getUserId());
        if (user == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED);
        }

        String realName = request.getRealName().trim();
        String phone = request.getPhone().trim();
        LocalDateTime now = LocalDateTime.now();

        // 仅允许自助更新真实姓名和联系电话，忽略其他越权字段
        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setRealName(realName);
        update.setPhone(phone);
        sysUserMapper.updateById(update);

        // 同事务同步关联的 service_staff 与 elder_profile 姓名和手机号，保持两端展示一致
        serviceStaffMapper.update(null, new LambdaUpdateWrapper<ServiceStaff>()
                .eq(ServiceStaff::getUserId, user.getId())
                .set(ServiceStaff::getStaffName, realName)
                .set(ServiceStaff::getPhone, phone)
                .set(ServiceStaff::getUpdateTime, now));
        elderProfileMapper.update(null, new LambdaUpdateWrapper<ElderProfile>()
                .eq(ElderProfile::getUserId, user.getId())
                .set(ElderProfile::getName, realName)
                .set(ElderProfile::getPhone, phone)
                .set(ElderProfile::getUpdateTime, now));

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

        List<Long> boundCommunityIds = loginUser.getRoles() != null && loginUser.getRoles().contains(RoleCode.AREA_ADMIN)
                ? sysUserCommunityMapper.selectCommunityIdsByUserId(loginUser.getUserId())
                : Collections.emptyList();
        String communityName = loginUser.getRoles() != null && loginUser.getRoles().contains(RoleCode.AREA_ADMIN)
                ? "区域管理(" + boundCommunityIds.size() + "个社区)"
                : loginUser.getCommunityName();

        return UserProfileResponse.builder()
                .id(loginUser.getUserId())
                .username(loginUser.getUsername())
                .realName(realName)
                .phone(phone)
                .communityId(loginUser.getCommunityId())
                .communityName(communityName)
                .boundCommunityIds(boundCommunityIds)
                .userType(loginUser.getUserType())
                .lastLoginTime(lastLoginTime)
                .roles(loginUser.getRoles())
                .permissions(loginUser.getPermissions())
                .build();
    }
}
