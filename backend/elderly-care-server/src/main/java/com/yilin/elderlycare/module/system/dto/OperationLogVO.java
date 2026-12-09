package com.yilin.elderlycare.module.system.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 操作审计日志列表展示对象
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OperationLogVO {

    private Long id;
    private String module;
    private String action;
    private String username;
    private String realName;
    private String requestUri;
    private String requestMethod;
    private String ip;
    private Integer success;
    private String errorMsg;
    private Long costMs;
    private LocalDateTime createTime;
}
