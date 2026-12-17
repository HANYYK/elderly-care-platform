package com.yilin.elderlycare.module.auth.service;

import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.auth.dto.CaptchaResponse;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 零依赖图形/算术人机校验服务（内存存储，2 分钟有效，校验即删）
 */
@Service
public class CaptchaService {

    private static final long TTL_SECONDS = 120L;

    private final Map<String, CaptchaEntry> store = new ConcurrentHashMap<>();

    public CaptchaResponse generate() {
        cleanupExpired();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int a = random.nextInt(1, 10);
        int b = random.nextInt(1, 10);
        boolean addition = random.nextBoolean();
        int answer;
        String question;
        if (addition) {
            answer = a + b;
            question = a + " + " + b + " = ?";
        } else {
            // 保证减法结果非负，降低普通用户计算心智负担
            int high = Math.max(a, b);
            int low = Math.min(a, b);
            answer = high - low;
            question = high + " - " + low + " = ?";
        }

        String captchaId = UUID.randomUUID().toString().replace("-", "");
        store.put(captchaId, new CaptchaEntry(String.valueOf(answer), Instant.now().plusSeconds(TTL_SECONDS)));
        return new CaptchaResponse(captchaId, question);
    }

    /**
     * 校验验证码并立即消费（一次性失效）
     */
    public void verifyAndConsume(String captchaId, String captchaAnswer) {
        if (!StringUtils.hasText(captchaId) || !StringUtils.hasText(captchaAnswer)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "验证码错误或已过期");
        }
        CaptchaEntry entry = store.remove(captchaId.trim());
        if (entry == null || Instant.now().isAfter(entry.expiresAt)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "验证码错误或已过期");
        }
        if (!entry.answer.equals(captchaAnswer.trim())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "验证码错误或已过期");
        }
    }

    public String getAnswerForTest(String captchaId) {
        CaptchaEntry entry = store.get(captchaId);
        return entry != null ? entry.answer : null;
    }

    private void cleanupExpired() {
        if (store.size() < 256) {
            return;
        }
        Instant now = Instant.now();
        store.entrySet().removeIf(e -> now.isAfter(e.getValue().expiresAt));
    }

    private record CaptchaEntry(String answer, Instant expiresAt) {
    }
}
