package com.yilin.elderlycare.module.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 服务执行过程记录实体（一笔订单对应一条执行记录 uk_exec_order）
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("service_execution_record")
public class ServiceExecutionRecord extends BaseEntity {
    private String taskResults;


    /** 服务订单ID（唯一） */
    private Long orderId;

    /** 执行服务人员ID */
    private Long staffId;

    /** 上门签到时间 */
    private LocalDateTime checkInTime;
    private Boolean arrivalConfirmed;

    /** 服务完成签退时间 */
    private LocalDateTime checkOutTime;

    /** 服务过程与执行总结 */
    private String serviceSummary;

    /** 异常情况补充说明 */
    private String abnormalNote;

    private String careAdvice;

    /** 执行状态：IN_PROGRESS/SUBMITTED/CONFIRMED */
    private String execStatus;

    /** 确认人用户ID */
    private Long confirmedByUserId;

    /** 用户确认完成时间 */
    private LocalDateTime confirmedAt;

    /** 上门签到照片访问路径（相对接口路径 /api/v1/files/{key}） */
    private String checkInPhotoUrl;

    /** 签到经度（可选） */
    private BigDecimal checkInLng;

    /** 签到纬度（可选） */
    private BigDecimal checkInLat;
}
