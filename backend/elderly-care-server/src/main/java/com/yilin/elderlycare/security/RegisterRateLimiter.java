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
 * 区域管理员公开注册按来源 IP 限流器（固定/滑动 1 小时窗口）
 */
@Component
public class RegisterRateLimiter {

    private static final long WINDOW_SECONDS = 3600L;

    @Value("${app.security.register-limit-per-hour:5}")
    private int limitPerHour;

    private final Map<String, WindowRecord> ipWindowMap = new ConcurrentHashMap<>();

    /**
     * 校验并记录一次注册请求；同 IP 每小时超过上限则抛 429
     */
    public void checkAndRecord(String clientIp) {
        int safeLimit = Math.max(1, limitPerHour);
        String key = StringUtils.hasText(clientIp) ? clientIp.trim() : "unknown";
        cleanupExpiredIfNecessary();
        long nowSec = Instant.now().getEpochSecond();

        WindowRecord record = ipWindowMap.computeIfAbsent(key, k -> new WindowRecord(nowSec));
        synchronized (record) {
            if (nowSec - record.windowStartSec >= WINDOW_SECONDS) {
                record.windowStartSec = nowSec;
                record.count = 1;
                return;
            }
            if (record.count >= safeLimit) {
                long remainMin = Math.max(1L, (record.windowStartSec + WINDOW_SECONDS - nowSec + 59) / 60);
                throw new BusinessException(ResultCode.TOO_MANY_REQUESTS,
                        "注册请求过于频繁，请 " + remainMin + " 分钟后再试");
            }
            record.count++;
        }
    }

    public void clearAll() {
        ipWindowMap.clear();
    }

    private void cleanupExpiredIfNecessary() {
        if (ipWindowMap.size() < 2048) {
            return;
        }
        long nowSec = Instant.now().getEpochSecond();
        ipWindowMap.entrySet().removeIf(entry -> nowSec - entry.getValue().windowStartSec >= WINDOW_SECONDS);
    }

    private static final class WindowRecord {
        private long windowStartSec;
        private int count;

        private WindowRecord(long windowStartSec) {
            this.windowStartSec = windowStartSec;
            this.count = 0;
        }
    }
}
