package com.yilin.elderlycare.common.security;

import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * @SchedulerOnly 切面：统一校验操作者未同时具备 WORKER 角色或 service_staff 档案
 */
@Aspect
@Component
@RequiredArgsConstructor
public class SchedulerOnlyAspect {

    private final StaffIdentityGuard staffIdentityGuard;

    @Before("@annotation(com.yilin.elderlycare.common.security.SchedulerOnly)")
    public void enforceSchedulerOnly(JoinPoint joinPoint) {
        LoginUser loginUser = null;
        for (Object arg : joinPoint.getArgs()) {
            if (arg instanceof LoginUser lu) {
                loginUser = lu;
                break;
            }
        }
        if (loginUser == null) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof LoginUser lu) {
                loginUser = lu;
            }
        }
        if (loginUser != null) {
            staffIdentityGuard.assertSchedulerOnly(loginUser);
        }
    }
}
