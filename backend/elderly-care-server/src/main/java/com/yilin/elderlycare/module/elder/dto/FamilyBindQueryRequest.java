package com.yilin.elderlycare.module.elder.dto;

import lombok.Data;

/**
 * 管理端家属绑定申请分页查询参数
 */
@Data
public class FamilyBindQueryRequest {

    private long pageNum = 1;
    private long pageSize = 10;
    private String bindStatus;
    private String keyword;
    private Long communityId;
}
