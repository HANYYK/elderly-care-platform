package com.yilin.elderlycare.module.file.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 本地文件上传目录配置（对应 app.upload.dir）
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.upload")
public class FileStorageProperties {

    /** 上传文件根目录，默认 ./uploads，生产可通过环境变量 APP_UPLOAD_DIR 覆盖 */
    private String dir = "./uploads";
}
