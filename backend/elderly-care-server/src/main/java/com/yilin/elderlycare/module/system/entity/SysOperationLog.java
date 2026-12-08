package com.yilin.elderlycare.module.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 系统操作审计日志实体
 */
@Data
@TableName("sys_operation_log")
public class SysOperationLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String username;
    private String module;
    private String action;
    private String requestMethod;
    private String requestUri;
    private String clientIp;
    private Long costMs;
    private Integer success;
    private String errorMessage;
    private LocalDateTime createTime;
}
