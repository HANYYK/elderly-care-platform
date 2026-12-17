package com.yilin.elderlycare.common.aspect;

import com.yilin.elderlycare.module.auth.dto.LoginRequest;
import com.yilin.elderlycare.module.auth.dto.RegisterAreaAdminRequest;
import com.yilin.elderlycare.module.system.entity.SysOperationLog;
import com.yilin.elderlycare.module.system.mapper.SysOperationLogMapper;
import com.yilin.elderlycare.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

/**
 * 操作审计日志切面：自动持久化关键业务操作记录到 sys_operation_log 表
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class OperationLogAspect {

    private final SysOperationLogMapper sysOperationLogMapper;

    @Around("@annotation(operationLog)")
    public Object recordLog(ProceedingJoinPoint joinPoint, OperationLog operationLog) throws Throwable {
        long startMs = System.currentTimeMillis();
        Object result;
        int success = 1;
        String errorMessage = null;
        LoginUser preLoginUser = extractCurrentLoginUser();

        try {
            result = joinPoint.proceed();
            return result;
        } catch (Throwable ex) {
            success = 0;
            String msg = ex.getMessage();
            errorMessage = (msg != null && msg.length() > 480) ? msg.substring(0, 480) : msg;
            throw ex;
        } finally {
            saveAuditLog(joinPoint, operationLog, System.currentTimeMillis() - startMs, success, errorMessage, preLoginUser);
        }
    }

    private LoginUser extractCurrentLoginUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser loginUser) {
            return loginUser;
        }
        return null;
    }

    private void saveAuditLog(ProceedingJoinPoint joinPoint,
                              OperationLog operationLog,
                              long costMs,
                              int success,
                              String errorMessage,
                              LoginUser preLoginUser) {
        try {
            SysOperationLog logEntity = new SysOperationLog();
            logEntity.setModule(operationLog.module());
            logEntity.setAction(operationLog.action());
            logEntity.setCostMs(costMs);
            logEntity.setSuccess(success);
            logEntity.setErrorMessage(errorMessage);
            logEntity.setCreateTime(LocalDateTime.now());

            // 登录在 proceed() 后才写入上下文，退出在 proceed() 中会清空上下文，故回退使用前置捕获的认证用户
            LoginUser loginUser = extractCurrentLoginUser();
            if (loginUser == null) {
                loginUser = preLoginUser;
            }
            if (loginUser != null) {
                logEntity.setUserId(loginUser.getUserId());
                logEntity.setUsername(truncate(loginUser.getUsername(), 50));
            } else {
                String attemptedUsername = extractAttemptedUsername(joinPoint);
                logEntity.setUsername(attemptedUsername != null ? truncate(attemptedUsername, 50) : "anonymous");
            }

            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                HttpServletRequest request = attrs.getRequest();
                logEntity.setRequestMethod(truncate(request.getMethod(), 16));
                logEntity.setRequestUri(truncate(request.getRequestURI(), 255));
                logEntity.setClientIp(truncate(extractClientIp(request), 64));
            } else {
                logEntity.setRequestMethod("UNKNOWN");
                logEntity.setRequestUri("UNKNOWN");
            }
            sysOperationLogMapper.insert(logEntity);
        } catch (Exception ex) {
            log.warn("写入操作审计日志失败: {}", ex.getMessage());
        }
    }

    private String extractAttemptedUsername(ProceedingJoinPoint joinPoint) {
        for (Object arg : joinPoint.getArgs()) {
            if (arg instanceof LoginRequest req && req.getUsername() != null && !req.getUsername().isBlank()) {
                return req.getUsername().trim();
            }
            if (arg instanceof RegisterAreaAdminRequest req && req.getUsername() != null && !req.getUsername().isBlank()) {
                return req.getUsername().trim();
            }
        }
        return null;
    }

    private String extractClientIp(HttpServletRequest request) {
        return request.getRemoteAddr();
    }

    private String truncate(String val, int maxLen) {
        if (val == null) {
            return null;
        }
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }
}
