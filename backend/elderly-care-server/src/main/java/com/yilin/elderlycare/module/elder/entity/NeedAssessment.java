package com.yilin.elderlycare.module.elder.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 社区养老服务需求辅助评估实体（仅用于社区服务安排参考，非医学诊断）
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("need_assessment")
public class NeedAssessment extends BaseEntity {

    /** 老人档案ID */
    private Long elderId;

    /** 评估执行人用户ID */
    private Long assessorUserId;

    /** 日常活动辅助自理分（0-100，分值越高表示日常自理能力越好） */
    private Integer adlScore;

    /** 居家环境照护需求分（0-50，分值越高表示居家照护支持需求越高） */
    private Integer livingRiskScore;

    /** 陪伴与社交支持需求分（0-50，分值越高表示日常陪伴支持需求越高） */
    private Integer socialSupportScore;

    /** 建议服务分级：LEVEL_1_LIGHT / LEVEL_2_MEDIUM / LEVEL_3_INTENSIVE */
    private String suggestedLevel;

    /** 建议服务项目分类标签（逗号分隔，来自6个社区服务分类） */
    private String recommendedServices;

    /** 辅助评估说明（仅作社区服务参考，非医学诊断） */
    private String assessmentNote;

    /** 评估执行时间 */
    private LocalDateTime assessedAt;
}
