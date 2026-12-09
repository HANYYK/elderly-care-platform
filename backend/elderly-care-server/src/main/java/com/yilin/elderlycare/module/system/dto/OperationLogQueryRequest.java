package com.yilin.elderlycare.module.system.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 操作审计日志分页查询参数
 */
@Data
public class OperationLogQueryRequest {

    /** 当前页码（从 1 开始） */
    private long pageNum = 1L;

    /** 每页条数（限制 1..100） */
    private long pageSize = 10L;

    /** 所属模块（精确匹配） */
    private String module;

    /** 操作描述（模糊匹配） */
    private String action;

    /** 操作人账号（模糊匹配） */
    private String username;

    /** 开始日期（含当天，ISO yyyy-MM-dd） */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateFrom;

    /** 结束日期（含当天，ISO yyyy-MM-dd） */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateTo;

    /** 操作结果筛选：1-成功，0-失败 */
    private Integer success;
}
