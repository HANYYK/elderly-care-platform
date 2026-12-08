package com.yilin.elderlycare.module.staff.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 批量生成排班结果统计
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StaffScheduleBatchResponse {

    private int totalRequested;
    private int createdCount;
    private int skippedCount;
}
