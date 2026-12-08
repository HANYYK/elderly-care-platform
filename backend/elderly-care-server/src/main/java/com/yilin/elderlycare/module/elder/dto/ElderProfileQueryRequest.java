package com.yilin.elderlycare.module.elder.dto;

import lombok.Data;

/**
 * 老人档案分页查询请求参数
 */
@Data
public class ElderProfileQueryRequest {

    private long pageNum = 1;
    private long pageSize = 10;
    private String keyword;
    private String careLevel;
    private String livingStatus;
    private Integer status;
    private Long communityId;
}
