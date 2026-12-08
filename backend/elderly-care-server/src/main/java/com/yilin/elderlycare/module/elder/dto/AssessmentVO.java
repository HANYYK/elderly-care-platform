package com.yilin.elderlycare.module.elder.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 社区养老需求辅助评估展示对象（非医学诊断）
 */
@Data
@Builder
public class AssessmentVO {

    private Long id;
    private Long elderId;
    private String elderCode;
    private String elderName;
    private String livingStatus;
    private Long communityId;
    private String communityName;
    private Long assessorUserId;
    private String assessorName;
    private Integer adlScore;
    private Integer livingRiskScore;
    private Integer socialSupportScore;

    /** 综合需求分 = (100 - adlScore) * 0.5 + livingRiskScore * 0.3 + socialSupportScore * 0.2（保留两位小数） */
    private BigDecimal compositeScore;

    /** 建议服务分级：LEVEL_1_LIGHT / LEVEL_2_MEDIUM / LEVEL_3_INTENSIVE */
    private String suggestedLevel;

    /** 建议服务分类标签（逗号分隔字符串） */
    private String recommendedServices;

    /** 建议服务分类标签列表（便于前端渲染标签） */
    private List<String> recommendedServiceList;

    /** 辅助评估说明 */
    private String assessmentNote;

    /** 评估时间 */
    private LocalDateTime assessedAt;

    /** 非医学诊断固定免责声明 */
    private String disclaimer;

    private LocalDateTime createTime;
}
