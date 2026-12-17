package com.yilin.elderlycare.module.system.service;

import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.AnalyticsMetricsConstants;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.system.dto.BusinessDashboardVO;
import com.yilin.elderlycare.module.system.mapper.DashboardAnalyticsMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 养老业务运营看板聚合服务（全部指标由数据库实时聚合，无任何模拟兜底数据）
 */
@Service
@RequiredArgsConstructor
public class BusinessDashboardService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;

    private final DashboardAnalyticsMapper dashboardAnalyticsMapper;

    public BusinessDashboardVO getBusinessDashboard(LoginUser loginUser) {
        return getBusinessDashboard(loginUser, null);
    }

    public BusinessDashboardVO getBusinessDashboard(LoginUser loginUser, Long requestedCommunityId) {
        // 1. 先按角色校验数据访问范围，再进行指标计算，避免越权数据进入聚合逻辑
        if (loginUser == null || loginUser.getRoles() == null) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问业务运营看板");
        }
        if (SecurityScopeUtils.isWorker(loginUser)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "上门服务人员无权访问管理端运营看板");
        }
        boolean isAreaAdmin = SecurityScopeUtils.isAreaAdmin(loginUser);
        boolean isDispatcher = SecurityScopeUtils.isDispatcher(loginUser);
        if (!isAreaAdmin && !isDispatcher) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问业务运营看板");
        }
        if (!isAreaAdmin && loginUser.getCommunityId() == null) {
            throw new BusinessException(ResultCode.FORBIDDEN, "当前社区调度员未绑定所属社区");
        }

        List<Long> boundIds = SecurityScopeUtils.visibleCommunityIds(loginUser);
        List<Long> targetIds;
        boolean isSummaryView;
        if (isAreaAdmin) {
            if (requestedCommunityId != null) {
                SecurityScopeUtils.assertCommunityAllowed(loginUser, requestedCommunityId);
                targetIds = List.of(requestedCommunityId);
                isSummaryView = false;
            } else {
                targetIds = boundIds;
                isSummaryView = true;
            }
        } else {
            // DISPATCHER 永远锁定本社区，忽略传入 communityId 参数
            targetIds = boundIds;
            isSummaryView = false;
        }

        LocalDate today = LocalDate.now();
        if (targetIds.isEmpty()) {
            return buildEmptyDashboard(today, isAreaAdmin);
        }

        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();
        LocalDateTime nextMonthStart = monthStart.plusMonths(1);
        LocalDateTime lastMonthStart = monthStart.minusMonths(1);

        // 2. KPI 口径：本月订单数、本月完成数（COMPLETED/EVALUATED）、当前待处理数、本月平均满意度、环比增幅
        DashboardAnalyticsMapper.MonthOrderStatsRow monthStats =
                dashboardAnalyticsMapper.selectMonthOrderStats(targetIds, monthStart, nextMonthStart);
        long monthOrderCount = monthStats != null ? monthStats.getMonthOrderCount() : 0L;
        long monthCompletedCount = monthStats != null ? monthStats.getMonthCompletedCount() : 0L;

        long lastMonthOrderCount = dashboardAnalyticsMapper.countOrdersInRange(
                targetIds, lastMonthStart, monthStart);
        long pendingOrderCount = dashboardAnalyticsMapper.countPendingOrders(targetIds);

        // 无评价时返回 null，避免用 0.00 误导运营判断
        BigDecimal rawSatisfaction = dashboardAnalyticsMapper.selectMonthAvgSatisfaction(
                targetIds, monthStart, nextMonthStart);
        BigDecimal avgSatisfaction = scaleNullable(rawSatisfaction, AnalyticsMetricsConstants.SATISFACTION_SCALE);

        // 上月订单数为 0 时分母无意义，返回 null
        BigDecimal orderGrowthRate = null;
        if (lastMonthOrderCount > 0) {
            orderGrowthRate = BigDecimal.valueOf(monthOrderCount - lastMonthOrderCount)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(lastMonthOrderCount),
                            AnalyticsMetricsConstants.GROWTH_RATE_SCALE,
                            RoundingMode.HALF_UP);
        }

        BusinessDashboardVO.KpiMetrics kpi = BusinessDashboardVO.KpiMetrics.builder()
                .monthOrderCount(monthOrderCount)
                .monthCompletedCount(monthCompletedCount)
                .pendingOrderCount(pendingOrderCount)
                .avgSatisfaction(avgSatisfaction)
                .orderGrowthRate(orderGrowthRate)
                .build();

        // 3. 近 30 天趋势：对无订单的日期补 0，保证折线时间轴连续不断裂
        LocalDate trendStartDate = today.minusDays(AnalyticsMetricsConstants.TREND_DAYS - 1L);
        List<DashboardAnalyticsMapper.DailyTrendRow> trendRows = dashboardAnalyticsMapper.selectDailyOrderTrend(
                targetIds, trendStartDate.atStartOfDay(), today.plusDays(1).atStartOfDay());
        Map<String, DashboardAnalyticsMapper.DailyTrendRow> trendMap = new HashMap<>();
        if (trendRows != null) {
            for (DashboardAnalyticsMapper.DailyTrendRow row : trendRows) {
                trendMap.put(row.getStatDate(), row);
            }
        }
        List<BusinessDashboardVO.OrderTrendItem> orderTrend = buildContinuousOrderTrend(trendStartDate, trendMap);

        // 4. 服务类型分布：使用公共口径常量映射中文标签
        List<DashboardAnalyticsMapper.CategoryCountRow> categoryRows =
                dashboardAnalyticsMapper.selectCategoryDistribution(targetIds);
        List<BusinessDashboardVO.CategoryDistributionItem> categoryDistribution = categoryRows == null
                ? Collections.emptyList()
                : categoryRows.stream()
                .map(row -> BusinessDashboardVO.CategoryDistributionItem.builder()
                        .category(row.getCategory())
                        .label(AnalyticsMetricsConstants.getCategoryLabel(row.getCategory()))
                        .count(row.getCnt())
                        .build())
                .toList();

        // 5. 人员在手负荷 Top 5：区域汇总视图不展示个人维度，单社区视图正常返回
        List<BusinessDashboardVO.StaffLoadTopItem> staffLoadTop;
        if (isSummaryView) {
            staffLoadTop = Collections.emptyList();
        } else {
            List<DashboardAnalyticsMapper.StaffLoadRow> staffRows = dashboardAnalyticsMapper.selectStaffLoadTop(
                    targetIds, AnalyticsMetricsConstants.STAFF_LOAD_TOP_LIMIT);
            staffLoadTop = staffRows == null
                    ? Collections.emptyList()
                    : staffRows.stream()
                    .map(row -> BusinessDashboardVO.StaffLoadTopItem.builder()
                            .staffId(row.getStaffId())
                            .staffName(row.getStaffName())
                            .orderCount(row.getOrderCount())
                            .avgRating(scaleNullable(row.getAvgRating(), AnalyticsMetricsConstants.SATISFACTION_SCALE))
                            .build())
                    .toList();
        }

        // 6. 满意度 1-5 星分布：固定补齐 5 个分值桶
        List<DashboardAnalyticsMapper.ScoreCountRow> scoreRows =
                dashboardAnalyticsMapper.selectSatisfactionDistribution(targetIds);
        Map<Integer, Long> scoreMap = new HashMap<>();
        if (scoreRows != null) {
            for (DashboardAnalyticsMapper.ScoreCountRow row : scoreRows) {
                scoreMap.put(row.getScore(), row.getCnt());
            }
        }
        List<BusinessDashboardVO.SatisfactionDistributionItem> satisfactionDistribution = buildSatisfactionBuckets(scoreMap);

        // 7. 社区对比：仅 AREA_ADMIN 返回，且严格限定为其绑定社区集合
        List<BusinessDashboardVO.CommunityComparisonItem> communityComparison = null;
        if (isAreaAdmin) {
            List<DashboardAnalyticsMapper.CommunityCompareRow> compareRows =
                    dashboardAnalyticsMapper.selectCommunityComparison(boundIds);
            communityComparison = compareRows == null
                    ? Collections.emptyList()
                    : compareRows.stream()
                    .map(row -> BusinessDashboardVO.CommunityComparisonItem.builder()
                            .communityId(row.getCommunityId())
                            .communityName(row.getCommunityName())
                            .orderCount(row.getOrderCount())
                            .completedCount(row.getCompletedCount())
                            .avgSatisfaction(scaleNullable(
                                    row.getAvgSatisfaction(), AnalyticsMetricsConstants.SATISFACTION_SCALE))
                            .build())
                    .toList();
        }

        // 8. 待审核与待派单最新 5 条预览
        List<BusinessDashboardVO.PendingOrderPreviewItem> reviews = toPreviewItems(
                dashboardAnalyticsMapper.selectPendingPreview(
                        targetIds,
                        OrderStatus.PENDING_REVIEW.name(),
                        AnalyticsMetricsConstants.PENDING_PREVIEW_LIMIT));
        List<BusinessDashboardVO.PendingOrderPreviewItem> dispatches = toPreviewItems(
                dashboardAnalyticsMapper.selectPendingPreview(
                        targetIds,
                        OrderStatus.PENDING_DISPATCH.name(),
                        AnalyticsMetricsConstants.PENDING_PREVIEW_LIMIT));

        return BusinessDashboardVO.builder()
                .kpi(kpi)
                .orderTrend(orderTrend)
                .categoryDistribution(categoryDistribution)
                .staffLoadTop(staffLoadTop)
                .satisfactionDistribution(satisfactionDistribution)
                .communityComparison(communityComparison)
                .pendingPreview(BusinessDashboardVO.PendingPreview.builder()
                        .reviews(reviews)
                        .dispatches(dispatches)
                        .build())
                .build();
    }

    private BusinessDashboardVO buildEmptyDashboard(LocalDate today, boolean isAreaAdmin) {
        LocalDate trendStartDate = today.minusDays(AnalyticsMetricsConstants.TREND_DAYS - 1L);
        return BusinessDashboardVO.builder()
                .kpi(BusinessDashboardVO.KpiMetrics.builder()
                        .monthOrderCount(0L)
                        .monthCompletedCount(0L)
                        .pendingOrderCount(0L)
                        .avgSatisfaction(null)
                        .orderGrowthRate(null)
                        .build())
                .orderTrend(buildContinuousOrderTrend(trendStartDate, Collections.emptyMap()))
                .categoryDistribution(Collections.emptyList())
                .staffLoadTop(Collections.emptyList())
                .satisfactionDistribution(buildSatisfactionBuckets(Collections.emptyMap()))
                .communityComparison(isAreaAdmin ? Collections.emptyList() : null)
                .pendingPreview(BusinessDashboardVO.PendingPreview.builder()
                        .reviews(Collections.emptyList())
                        .dispatches(Collections.emptyList())
                        .build())
                .build();
    }

    private List<BusinessDashboardVO.OrderTrendItem> buildContinuousOrderTrend(
            LocalDate trendStartDate,
            Map<String, DashboardAnalyticsMapper.DailyTrendRow> trendMap) {
        List<BusinessDashboardVO.OrderTrendItem> orderTrend = new ArrayList<>(AnalyticsMetricsConstants.TREND_DAYS);
        for (int i = 0; i < AnalyticsMetricsConstants.TREND_DAYS; i++) {
            String dateStr = trendStartDate.plusDays(i).format(DATE_FMT);
            DashboardAnalyticsMapper.DailyTrendRow row = trendMap.get(dateStr);
            orderTrend.add(BusinessDashboardVO.OrderTrendItem.builder()
                    .date(dateStr)
                    .total(row != null ? row.getTotal() : 0L)
                    .completed(row != null ? row.getCompleted() : 0L)
                    .build());
        }
        return orderTrend;
    }

    private List<BusinessDashboardVO.SatisfactionDistributionItem> buildSatisfactionBuckets(Map<Integer, Long> scoreMap) {
        List<BusinessDashboardVO.SatisfactionDistributionItem> result = new ArrayList<>(5);
        for (int s = AnalyticsMetricsConstants.SATISFACTION_MIN_SCORE;
             s <= AnalyticsMetricsConstants.SATISFACTION_MAX_SCORE; s++) {
            result.add(BusinessDashboardVO.SatisfactionDistributionItem.builder()
                    .score(s)
                    .count(scoreMap.getOrDefault(s, 0L))
                    .build());
        }
        return result;
    }

    private List<BusinessDashboardVO.PendingOrderPreviewItem> toPreviewItems(
            List<DashboardAnalyticsMapper.PendingPreviewRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        return rows.stream()
                .map(row -> BusinessDashboardVO.PendingOrderPreviewItem.builder()
                        .orderId(row.getOrderId())
                        .orderNo(row.getOrderNo())
                        .elderName(row.getElderName())
                        .serviceItemName(row.getServiceItemName())
                        .createTime(row.getCreateTime())
                        .build())
                .toList();
    }

    private BigDecimal scaleNullable(BigDecimal value, int scale) {
        return value == null ? null : value.setScale(scale, RoundingMode.HALF_UP);
    }
}
