package com.yilin.elderlycare.module.staff.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 服务人员排班查询参数
 */
@Data
public class StaffScheduleQueryRequest {

    private long pageNum = 1L;
    private long pageSize = 200L;
    private Long staffId;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate workDateFrom;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate workDateTo;

    private String shiftSlot;
    private String scheduleStatus;
    private Long communityId;
}
