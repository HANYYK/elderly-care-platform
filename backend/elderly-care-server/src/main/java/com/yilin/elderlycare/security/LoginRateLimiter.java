package com.yilin.elderlycare.security;

import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录防暴力破解滑动窗口限流器（按账号与来源 IP 双维度计数）
 */
@Component
public class LoginRateLimiter {

    @Value("${app.security.login-rate-limit.enabled:true}")
    private boolean enabled;

    @Value("${app.security.login-rate-limit.max-attempts:5}")
    private int maxAttempts;

    @Value("${app.security.login-rate-limit.lock-minutes:15}")
    private int lockMinutes;

    private final Map<String, AttemptRecord> attemptMap = new ConcurrentHashMap<>();

    public void checkAllowed(String username, String clientIp) {
        if (!enabled) {
            return;
        }
        cleanupExpiredIfNecessary();
        long nowSec = Instant.now().getEpochSecond();
        checkKey(buildUserKey(username), nowSec, maxAttempts);
        if (StringUtils.hasText(clientIp)) {
            checkKey(buildIpKey(clientIp), nowSec, Math.max(maxAttempts * 4, 20));
        }
    }

    public void recordFailure(String username, String clientIp) {
        if (!enabled) {
            return;
        }
        long nowSec = Instant.now().getEpochSecond();
        incrementKey(buildUserKey(username), nowSec);
        if (StringUtils.hasText(clientIp)) {
            incrementKey(buildIpKey(clientIp), nowSec);
        }
    }

    public void clearOnSuccess(String username, String clientIp) {
        attemptMap.remove(buildUserKey(username));
        if (StringUtils.hasText(clientIp)) {
            attemptMap.remove(buildIpKey(clientIp));
        }
    }

    public void clearAll() {
        attemptMap.clear();
    }

    private void checkKey(String key, long nowSec, int limit) {
        AttemptRecord record = attemptMap.get(key);
        if (record == null) {
            return;
        }
        long windowSec = Math.max(1L, lockMinutes * 60L);
        synchronized (record) {
            if (nowSec - record.windowStartSec >= windowSec) {
                attemptMap.remove(key, record);
                return;
            }
            if (record.failCount >= limit) {
                long remainMin = Math.max(1L, (record.windowStartSec + windowSec - nowSec + 59) / 60);
                throw new BusinessException(ResultCode.TOO_MANY_REQUESTS,
                        "登录失败次数过多，请 " + remainMin + " 分钟后再试");
            }
        }
    }

    private void incrementKey(String key, long nowSec) {
        long windowSec = Math.max(1L, lockMinutes * 60L);
        AttemptRecord record = attemptMap.computeIfAbsent(key, k -> new AttemptRecord(nowSec));
        synchronized (record) {
            if (nowSec - record.windowStartSec >= windowSec) {
                record.windowStartSec = nowSec;
                record.failCount = 1;
            } else {
                record.failCount++;
            }
        }
    }

    private void cleanupExpiredIfNecessary() {
        if (attemptMap.size() < 2048) {
            return;
        }
        long nowSec = Instant.now().getEpochSecond();
        long windowSec = Math.max(1L, lockMinutes * 60L);
        attemptMap.entrySet().removeIf(entry -> nowSec - entry.getValue().windowStartSec >= windowSec);
    }

    private String buildUserKey(String username) {
        return "u:" + (username == null ? "" : username.trim().toLowerCase());
    }

    private String buildIpKey(String clientIp) {
        return "ip:" + clientIp.trim();
    }

    private static final class AttemptRecord {
        private long windowStartSec;
        private int failCount;

        private AttemptRecord(long windowStartSec) {
            this.windowStartSec = windowStartSec;
            this.failCount = 0;
        }
    }
}
