package com.yilin.elderlycare.module.system.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 养老业务运营看板聚合响应对象
 */
@Data
@Builder
public class BusinessDashboardVO {

    private KpiMetrics kpi;
    private List<OrderTrendItem> orderTrend;
    private List<CategoryDistributionItem> categoryDistribution;
    private List<StaffLoadTopItem> staffLoadTop;
    private List<SatisfactionDistributionItem> satisfactionDistribution;

    /** 仅 AREA_ADMIN 返回；DISPATCHER 角色置 null 且不序列化该字段 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<CommunityComparisonItem> communityComparison;

    private PendingPreview pendingPreview;

    @Data
    @Builder
    public static class KpiMetrics {
        private long monthOrderCount;
        private long monthCompletedCount;
        private long pendingOrderCount;
        private BigDecimal avgSatisfaction;
        private BigDecimal orderGrowthRate;
    }

    @Data
    @Builder
    public static class OrderTrendItem {
        private String date;
        private long total;
        private long completed;
    }

    @Data
    @Builder
    public static class CategoryDistributionItem {
        private String category;
        private String label;
        private long count;
    }

    @Data
    @Builder
    public static class StaffLoadTopItem {
        private Long staffId;
        private String staffName;
        private long orderCount;
        private BigDecimal avgRating;
    }

    @Data
    @Builder
    public static class SatisfactionDistributionItem {
        private int score;
        private long count;
    }

    @Data
    @Builder
    public static class CommunityComparisonItem {
        private Long communityId;
        private String communityName;
        private long orderCount;
        private long completedCount;
        private BigDecimal avgSatisfaction;
    }

    @Data
    @Builder
    public static class PendingPreview {
        private List<PendingOrderPreviewItem> reviews;
        private List<PendingOrderPreviewItem> dispatches;
    }

    @Data
    @Builder
    public static class PendingOrderPreviewItem {
        private Long orderId;
        private String orderNo;
        private String elderName;
        private String serviceItemName;
        private LocalDateTime createTime;
    }
}
