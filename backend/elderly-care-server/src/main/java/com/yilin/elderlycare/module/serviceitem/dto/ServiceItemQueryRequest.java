package com.yilin.elderlycare.module.serviceitem.dto;

import lombok.Data;

/**
 * 管理端服务项目分页查询条件
 */
@Data
public class ServiceItemQueryRequest {

    private long pageNum = 1;
    private long pageSize = 10;
    private String keyword;
    private String category;
    private Integer status;
    private Long communityId;
}
