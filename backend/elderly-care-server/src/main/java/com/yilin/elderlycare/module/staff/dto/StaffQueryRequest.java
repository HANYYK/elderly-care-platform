package com.yilin.elderlycare.module.staff.dto;

import lombok.Data;

/**
 * 服务人员分页查询参数
 */
@Data
public class StaffQueryRequest {

    private long pageNum = 1L;
    private long pageSize = 10L;
    private String keyword;
    private String serviceStatus;
    private String skillCode;
    private Long communityId;
}
