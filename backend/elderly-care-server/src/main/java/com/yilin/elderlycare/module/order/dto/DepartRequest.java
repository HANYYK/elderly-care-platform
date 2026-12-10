package com.yilin.elderlycare.module.order.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 服务人员出发留痕请求体（经纬度均可选；定位不可用或被拒时允许为空）
 */
@Data
public class DepartRequest {

    /** 出发位置经度（可选，范围 -180 至 180） */
    private BigDecimal lng;

    /** 出发位置纬度（可选，范围 -90 至 90） */
    private BigDecimal lat;
}
