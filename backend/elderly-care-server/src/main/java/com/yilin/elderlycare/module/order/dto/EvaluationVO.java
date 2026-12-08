package com.yilin.elderlycare.module.order.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 服务评价展示视图对象
 */
@Data
public class EvaluationVO {

    private Long id;
    private Long orderId;
    private Long elderId;
    private String elderName;
    private Long staffId;
    private String staffName;
    private Long evaluatorUserId;
    private String evaluatorName;
    private Integer overallScore;
    private Integer punctualityScore;
    private Integer attitudeScore;
    private String commentText;
    private LocalDateTime createTime;
}
