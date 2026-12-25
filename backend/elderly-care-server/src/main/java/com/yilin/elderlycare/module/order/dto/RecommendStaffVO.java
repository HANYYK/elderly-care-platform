package com.yilin.elderlycare.module.order.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

/**
 * 智能推荐派单候选人员视图对象（含 100 分制可解释评分与命中原因）
 */
@Data
public class RecommendStaffVO {
    private Integer remainingMinutes;
    private Integer familiarServiceCount;
    private java.util.Map<String,BigDecimal> scoreBreakdown;


    private Long staffId;
    private String staffCode;
    private String staffName;
    private String jobTitle;
    private Long communityId;
    private String communityName;
    private BigDecimal avgRating;
    private Long scheduleId;
    private Integer remainingQuota;
    private Integer todayOrderCount;
    private BigDecimal recommendScore;
    private List<String> matchReasons = Collections.emptyList();
}
