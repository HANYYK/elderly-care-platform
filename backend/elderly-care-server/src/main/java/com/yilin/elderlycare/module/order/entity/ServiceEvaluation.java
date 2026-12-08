package com.yilin.elderlycare.module.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 养老服务多维评价实体（一笔订单对应一条评价 uk_eval_order）
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("service_evaluation")
public class ServiceEvaluation extends BaseEntity {

    /** 关联服务订单ID（唯一） */
    private Long orderId;

    /** 被服务老人档案ID */
    private Long elderId;

    /** 被评价服务人员ID */
    private Long staffId;

    /** 评价人用户ID */
    private Long evaluatorUserId;

    /** 综合满意度评分（1-5星） */
    private Integer overallScore;

    /** 准时到达评分（1-5星） */
    private Integer punctualityScore;

    /** 服务态度评分（1-5星） */
    private Integer attitudeScore;

    /** 文字评价内容（可空） */
    private String commentText;
}
