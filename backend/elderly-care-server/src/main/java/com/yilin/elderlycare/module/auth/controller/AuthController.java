package com.yilin.elderlycare.module.auth.controller;

import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.auth.dto.CaptchaResponse;
import com.yilin.elderlycare.module.auth.dto.ChangePasswordRequest;
import com.yilin.elderlycare.module.auth.dto.LoginRequest;
import com.yilin.elderlycare.module.auth.dto.LoginResponse;
import com.yilin.elderlycare.module.auth.dto.PublicCommunityContactVO;
import com.yilin.elderlycare.module.auth.dto.RegisterAreaAdminRequest;
import com.yilin.elderlycare.module.auth.dto.RegisterAreaAdminResponse;
import com.yilin.elderlycare.module.auth.dto.UpdateProfileRequest;
import com.yilin.elderlycare.module.auth.dto.UserProfileResponse;
import com.yilin.elderlycare.module.auth.service.AuthService;
import com.yilin.elderlycare.module.auth.service.CaptchaService;
import com.yilin.elderlycare.module.system.service.CommunityService;
import com.yilin.elderlycare.security.JwtAuthenticationFilter;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 认证授权接口
 */
@Tag(name = "认证管理", description = "登录、退出与当前用户信息接口")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final CaptchaService captchaService;
    private final CommunityService communityService;

    @Operation(summary = "获取公开社区服务台联系方式（供登录帮助弹窗展示）")
    @GetMapping("/community-contacts")
    public Result<List<PublicCommunityContactVO>> communityContacts() {
        return Result.success(communityService.listPublicCommunityContacts());
    }

    @Operation(summary = "获取算术人机验证码")
    @GetMapping("/captcha")
    public Result<CaptchaResponse> captcha() {
        return Result.success(captchaService.generate());
    }

    @Operation(summary = "区域管理员自助注册（同时新建并绑定首个社区）")
    @OperationLog(module = "认证模块", action = "区域管理员自助注册")
    @PostMapping("/register-area-admin")
    public Result<RegisterAreaAdminResponse> registerAreaAdmin(@Valid @RequestBody RegisterAreaAdminRequest request,
                                                               HttpServletRequest httpRequest) {
        return Result.success("注册成功，请登录",
                authService.registerAreaAdmin(request, httpRequest.getRemoteAddr()));
    }

    @Operation(summary = "用户登录")
    @OperationLog(module = "认证模块", action = "用户登录")
    @PostMapping("/login")
    public Result<LoginResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return Result.success("登录成功", authService.login(request, httpRequest.getRemoteAddr()));
    }

    @Operation(summary = "用户退出")
    @OperationLog(module = "认证模块", action = "用户退出登录")
    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        authService.logout(JwtAuthenticationFilter.extractBearerToken(request));
        return Result.success("退出成功", null);
    }

    @Operation(summary = "获取当前登录用户信息")
    @GetMapping("/me")
    public Result<UserProfileResponse> me() {
        return Result.success(authService.getCurrentUserProfile());
    }

    @Operation(summary = "修改当前用户登录密码")
    @OperationLog(module = "认证模块", action = "修改登录密码")
    @PostMapping("/password")
    public Result<Void> changePassword(
            @AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest httpRequest) {
        authService.changePassword(loginUser, request, JwtAuthenticationFilter.extractBearerToken(httpRequest));
        return Result.success("密码已修改，请重新登录", null);
    }

    @Operation(summary = "修改当前用户个人资料")
    @OperationLog(module = "认证模块", action = "修改个人资料")
    @PutMapping("/profile")
    public Result<UserProfileResponse> updateProfile(
            @AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody UpdateProfileRequest request) {
        return Result.success("个人资料已更新", authService.updateProfile(loginUser, request));
    }
}
