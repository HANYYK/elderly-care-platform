package com.yilin.elderlycare.module.order.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 服务人员出发留痕响应对象
 */
@Data
public class DepartResultVO {

    private Long orderId;
    private LocalDateTime departTime;
    private BigDecimal departLng;
    private BigDecimal departLat;
}
