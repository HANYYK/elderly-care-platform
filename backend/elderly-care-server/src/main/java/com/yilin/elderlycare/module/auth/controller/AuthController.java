package com.yilin.elderlycare.module.auth.controller;

import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.auth.dto.LoginRequest;
import com.yilin.elderlycare.module.auth.dto.LoginResponse;
import com.yilin.elderlycare.module.auth.dto.UserProfileResponse;
import com.yilin.elderlycare.module.auth.service.AuthService;
import com.yilin.elderlycare.security.JwtAuthenticationFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证授权接口
 */
@Tag(name = "认证管理", description = "登录、退出与当前用户信息接口")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "用户登录")
    @OperationLog(module = "认证模块", action = "用户登录")
    @PostMapping("/login")
    public Result<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return Result.success("登录成功", authService.login(request));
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
}
