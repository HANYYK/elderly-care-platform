package com.yilin.elderlycare.module.file.controller;

import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.file.dto.FileUploadResponse;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 服务凭证图片安全上传与鉴权读取接口
 */
@Tag(name = "文件服务", description = "服务签到照片安全上传与鉴权读取接口")
@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private static final int UPLOAD_RATE_LIMIT_PER_MINUTE = 30;
    private static final long UPLOAD_WINDOW_SECONDS = 60L;
    private static final int UPLOAD_WINDOW_CLEANUP_THRESHOLD = 1024;

    private final FileStorageService fileStorageService;
    private final Map<Long, Deque<Long>> uploadWindowMap = new ConcurrentHashMap<>();

    @Operation(summary = "上传服务凭证图片（双白名单 + 5MB 上限）")
    @OperationLog(module = "文件服务", action = "上传签到照片")
    @PreAuthorize("hasAuthority('order:execute')")
    @PostMapping("/upload")
    public Result<FileUploadResponse> upload(@RequestParam("file") MultipartFile file,
                                             @AuthenticationPrincipal LoginUser loginUser) {
        enforceUploadRateLimit(loginUser);
        return Result.success("上传成功", fileStorageService.uploadImage(file, loginUser));
    }

    private void enforceUploadRateLimit(LoginUser loginUser) {
        if (loginUser == null || loginUser.getUserId() == null) {
            return;
        }
        long nowSec = Instant.now().getEpochSecond();
        cleanupExpiredIfNecessary(nowSec);
        Deque<Long> timestamps = uploadWindowMap.computeIfAbsent(loginUser.getUserId(), k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && nowSec - timestamps.peekFirst() >= UPLOAD_WINDOW_SECONDS) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= UPLOAD_RATE_LIMIT_PER_MINUTE) {
                throw new BusinessException(ResultCode.TOO_MANY_REQUESTS, "上传过于频繁，请稍后再试");
            }
            timestamps.addLast(nowSec);
        }
    }

    private void cleanupExpiredIfNecessary(long nowSec) {
        if (uploadWindowMap.size() < UPLOAD_WINDOW_CLEANUP_THRESHOLD) {
            return;
        }
        evictExpiredUploadWindows(nowSec);
    }

    /**
     * 清理已过期的空闲限流窗口条目，防止长期运行在内存中持续累积
     */
    public int evictExpiredUploadWindows(long nowSec) {
        int removed = 0;
        for (Map.Entry<Long, Deque<Long>> entry : uploadWindowMap.entrySet()) {
            Deque<Long> timestamps = entry.getValue();
            boolean shouldRemove;
            synchronized (timestamps) {
                while (!timestamps.isEmpty() && nowSec - timestamps.peekFirst() >= UPLOAD_WINDOW_SECONDS) {
                    timestamps.pollFirst();
                }
                shouldRemove = timestamps.isEmpty();
            }
            if (shouldRemove && uploadWindowMap.remove(entry.getKey(), timestamps)) {
                removed++;
            }
        }
        return removed;
    }

    public int getUploadWindowSize() {
        return uploadWindowMap.size();
    }

    @Operation(summary = "鉴权读取服务凭证图片")
    @GetMapping("/{fileKey}")
    public void download(@PathVariable String fileKey,
                         @AuthenticationPrincipal LoginUser loginUser,
                         HttpServletResponse response) throws IOException {
        FileStorageService.AuthorizedFile file = fileStorageService.loadAuthorizedFile(fileKey, loginUser);
        response.setContentType(file.contentType());
        response.setHeader("Cache-Control", "private, no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentLengthLong(Files.size(file.path()));
        Files.copy(file.path(), response.getOutputStream());
        response.flushBuffer();
    }
}
