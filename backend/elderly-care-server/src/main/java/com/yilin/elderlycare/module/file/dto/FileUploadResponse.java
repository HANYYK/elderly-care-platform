package com.yilin.elderlycare.module.file.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文件上传响应 DTO（仅返回不可枚举的 UUID fileKey，绝不返回服务器绝对路径）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FileUploadResponse {

    private String fileKey;
}
