package com.yilin.elderlycare.common.constant;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 养老业务运营指标口径常量（供看板聚合与派单算法实验共用单一事实来源）
 */
public final class AnalyticsMetricsConstants {

    /** 视为已完成的订单状态集合 */
    public static final List<String> COMPLETED_ORDER_STATUSES = List.of(
            OrderStatus.COMPLETED.name(),
            OrderStatus.EVALUATED.name()
    );

    /** 视为待处理（尚未终结且未驳回/取消）的订单状态集合 */
    public static final List<String> PENDING_ORDER_STATUSES = List.of(
            OrderStatus.PENDING_REVIEW.name(),
            OrderStatus.PENDING_DISPATCH.name(),
            OrderStatus.DISPATCHED.name(),
            OrderStatus.ACCEPTED.name(),
            OrderStatus.IN_SERVICE.name(),
            OrderStatus.PENDING_CONFIRM.name()
    );

    /** 计入当前在手负荷的有效派单状态集合 */
    public static final List<String> ACTIVE_DISPATCH_STATUSES = List.of(
            "PENDING_ACCEPT",
            "ACCEPTED"
    );

    /** 6 大养老服务分类标准中文名称映射（保持展示顺序） */
    public static final Map<String, String> SERVICE_CATEGORY_LABELS;

    static {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("MEAL", "助餐服务");
        map.put("CLEANING", "居家保洁");
        map.put("BATH", "上门助浴");
        map.put("ESCORT", "就医陪诊");
        map.put("REHAB", "康复陪伴");
        map.put("COMPANION", "关怀陪伴");
        SERVICE_CATEGORY_LABELS = Collections.unmodifiableMap(map);
    }

    /** 订单趋势统计窗口天数 */
    public static final int TREND_DAYS = 30;

    /** 人员负荷排行榜人数上限 */
    public static final int STAFF_LOAD_TOP_LIMIT = 5;

    /** 待办列表每类预览条数上限 */
    public static final int PENDING_PREVIEW_LIMIT = 5;

    /** 满意度评分最小与最大星级 */
    public static final int SATISFACTION_MIN_SCORE = 1;
    public static final int SATISFACTION_MAX_SCORE = 5;

    /** 平均满意度与环比增长率保留小数位数 */
    public static final int SATISFACTION_SCALE = 2;
    public static final int GROWTH_RATE_SCALE = 1;

    private AnalyticsMetricsConstants() {
    }

    /**
     * 获取服务分类中文名称（未知分类回退原编码）
     */
    public static String getCategoryLabel(String category) {
        if (category == null) {
            return "";
        }
        return SERVICE_CATEGORY_LABELS.getOrDefault(category, category);
    }
}
