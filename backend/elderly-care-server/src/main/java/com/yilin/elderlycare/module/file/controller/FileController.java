package com.yilin.elderlycare.module.file.controller;

import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.file.dto.FileUploadResponse;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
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

/**
 * 服务凭证图片安全上传与鉴权读取接口
 */
@Tag(name = "文件服务", description = "服务签到照片安全上传与鉴权读取接口")
@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final FileStorageService fileStorageService;

    @Operation(summary = "上传服务凭证图片（双白名单 + 5MB 上限）")
    @OperationLog(module = "文件服务", action = "上传签到照片")
    @PostMapping("/upload")
    public Result<FileUploadResponse> upload(@RequestParam("file") MultipartFile file,
                                             @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("上传成功", fileStorageService.uploadImage(file, loginUser));
    }

    @Operation(summary = "鉴权读取服务凭证图片")
    @GetMapping("/{fileKey}")
    public void download(@PathVariable String fileKey,
                         @AuthenticationPrincipal LoginUser loginUser,
                         HttpServletResponse response) throws IOException {
        FileStorageService.AuthorizedFile file = fileStorageService.loadAuthorizedFile(fileKey, loginUser);
        response.setContentType(file.contentType());
        response.setHeader("Cache-Control", "private, max-age=300");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentLengthLong(Files.size(file.path()));
        Files.copy(file.path(), response.getOutputStream());
        response.flushBuffer();
    }
}
