package com.yilin.elderlycare.module.serviceitem.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 服务项目上下架状态变更响应（下架存在待办订单时附带提示而不阻断）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ServiceItemStatusResponse {

    private Long id;
    private Integer status;
    private String warning;
}
