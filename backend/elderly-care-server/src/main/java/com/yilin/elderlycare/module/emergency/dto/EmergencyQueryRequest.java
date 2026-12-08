package com.yilin.elderlycare.module.emergency.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 管理端紧急事件分页查询参数
 */
@Data
public class EmergencyQueryRequest {

    private long pageNum = 1;
    private long pageSize = 10;

    /** 事件状态筛选：REPORTED/DISPATCHED/PROCESSING/RESOLVED/FALSE_ALARM */
    private String eventStatus;

    /** 严重程度筛选：LOW/MEDIUM/HIGH */
    private String severityLevel;

    /** 上报开始日期（含当天） */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateFrom;

    /** 上报结束日期（含当天） */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateTo;

    /** 所属社区筛选（仅 ADMIN 生效） */
    private Long communityId;
}
