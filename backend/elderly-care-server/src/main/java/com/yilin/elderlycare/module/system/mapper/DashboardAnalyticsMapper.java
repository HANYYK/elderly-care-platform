package com.yilin.elderlycare.module.system.mapper;

import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 养老业务运营看板聚合查询 Mapper（全部由 MySQL 8 执行 GROUP BY 聚合，并强制按社区与逻辑删除过滤）
 */
@Mapper
public interface DashboardAnalyticsMapper {

    /**
     * 统计指定月份区间内的订单总数与已完成（COMPLETED/EVALUATED）订单数
     */
    @Select("""
            <script>
            SELECT COUNT(*) AS monthOrderCount,
                   COALESCE(SUM(CASE WHEN order_status IN ('COMPLETED', 'EVALUATED') THEN 1 ELSE 0 END), 0) AS monthCompletedCount
            FROM service_order
            WHERE deleted = 0
              AND create_time &gt;= #{monthStart}
              AND create_time &lt; #{nextMonthStart}
            <choose>
              <when test="communityIds != null and !communityIds.isEmpty()">
                AND community_id IN
                <foreach item="cid" collection="communityIds" open="(" separator="," close=")">
                  #{cid}
                </foreach>
              </when>
              <otherwise>
                AND 1 = 0
              </otherwise>
            </choose>
            </script>
            """)
    MonthOrderStatsRow selectMonthOrderStats(@Param("communityIds") List<Long> communityIds,
                                             @Param("monthStart") LocalDateTime monthStart,
                                             @Param("nextMonthStart") LocalDateTime nextMonthStart);

    /**
     * 统计指定时间窗口内的订单总数（用于计算上月基数）
     */
    @Select("""
            <script>
            SELECT COUNT(*)
            FROM service_order
            WHERE deleted = 0
              AND create_time &gt;= #{startTime}
              AND create_time &lt; #{endTime}
            <choose>
              <when test="communityIds != null and !communityIds.isEmpty()">
                AND community_id IN
                <foreach item="cid" collection="communityIds" open="(" separator="," close=")">
                  #{cid}
                </foreach>
              </when>
              <otherwise>
                AND 1 = 0
              </otherwise>
            </choose>
            </script>
            """)
    long countOrdersInRange(@Param("communityIds") List<Long> communityIds,
                            @Param("startTime") LocalDateTime startTime,
                            @Param("endTime") LocalDateTime endTime);

    /**
     * 统计当前待处理订单总数（涵盖待审核至待用户确认的 6 个未终结流转状态）
     */
    @Select("""
            <script>
            SELECT COUNT(*)
            FROM service_order
            WHERE deleted = 0
              AND order_status IN (
                  'PENDING_REVIEW', 'PENDING_DISPATCH', 'DISPATCHED',
                  'ACCEPTED', 'IN_SERVICE', 'PENDING_CONFIRM'
              )
            <choose>
              <when test="communityIds != null and !communityIds.isEmpty()">
                AND community_id IN
                <foreach item="cid" collection="communityIds" open="(" separator="," close=")">
                  #{cid}
                </foreach>
              </when>
              <otherwise>
                AND 1 = 0
              </otherwise>
            </choose>
            </script>
            """)
    long countPendingOrders(@Param("communityIds") List<Long> communityIds);

    /**
     * 计算本月评价平均总体满意度（无评价记录时 SQL AVG 返回 NULL）
     */
    @Select("""
            <script>
            SELECT AVG(e.overall_score)
            FROM service_evaluation e
            INNER JOIN service_order o ON e.order_id = o.id AND o.deleted = 0
            WHERE e.deleted = 0
              AND e.create_time &gt;= #{monthStart}
              AND e.create_time &lt; #{nextMonthStart}
            <choose>
              <when test="communityIds != null and !communityIds.isEmpty()">
                AND o.community_id IN
                <foreach item="cid" collection="communityIds" open="(" separator="," close=")">
                  #{cid}
                </foreach>
              </when>
              <otherwise>
                AND 1 = 0
              </otherwise>
            </choose>
            </script>
            """)
    BigDecimal selectMonthAvgSatisfaction(@Param("communityIds") List<Long> communityIds,
                                          @Param("monthStart") LocalDateTime monthStart,
                                          @Param("nextMonthStart") LocalDateTime nextMonthStart);

    /**
     * 按日统计近 30 天订单量与已完成量（无订单日期由 Service 层补 0）
     */
    @Select("""
            <script>
            SELECT DATE_FORMAT(create_time, '%Y-%m-%d') AS statDate,
                   COUNT(*) AS total,
                   COALESCE(SUM(CASE WHEN order_status IN ('COMPLETED', 'EVALUATED') THEN 1 ELSE 0 END), 0) AS completed
            FROM service_order
            WHERE deleted = 0
              AND create_time &gt;= #{startTime}
              AND create_time &lt; #{endTime}
            <choose>
              <when test="communityIds != null and !communityIds.isEmpty()">
                AND community_id IN
                <foreach item="cid" collection="communityIds" open="(" separator="," close=")">
                  #{cid}
                </foreach>
              </when>
              <otherwise>
                AND 1 = 0
              </otherwise>
            </choose>
            GROUP BY DATE_FORMAT(create_time, '%Y-%m-%d')
            ORDER BY statDate ASC
            </script>
            """)
    List<DailyTrendRow> selectDailyOrderTrend(@Param("communityIds") List<Long> communityIds,
                                              @Param("startTime") LocalDateTime startTime,
                                              @Param("endTime") LocalDateTime endTime);

    /**
     * 统计服务分类订单分布（关联 service_item.category，排除已逻辑删除订单）
     */
    @Select("""
            <script>
            SELECT i.category AS category,
                   COUNT(*) AS cnt
            FROM service_order o
            INNER JOIN service_item i ON o.service_item_id = i.id
            WHERE o.deleted = 0
            <choose>
              <when test="communityIds != null and !communityIds.isEmpty()">
                AND o.community_id IN
                <foreach item="cid" collection="communityIds" open="(" separator="," close=")">
                  #{cid}
                </foreach>
              </when>
              <otherwise>
                AND 1 = 0
              </otherwise>
            </choose>
            GROUP BY i.category
            ORDER BY cnt DESC, i.category ASC
            </script>
            """)
    List<CategoryCountRow> selectCategoryDistribution(@Param("communityIds") List<Long> communityIds);

    /**
     * 统计服务人员在手负荷 Top N（派单状态为 PENDING_ACCEPT/ACCEPTED）
     */
    @Select("""
            <script>
            SELECT d.staff_id AS staffId,
                   s.staff_name AS staffName,
                   COUNT(*) AS orderCount,
                   s.avg_rating AS avgRating
            FROM order_dispatch d
            INNER JOIN service_staff s ON d.staff_id = s.id AND s.deleted = 0
            INNER JOIN service_order o ON d.order_id = o.id AND o.deleted = 0
            WHERE d.deleted = 0
              AND d.dispatch_status IN ('PENDING_ACCEPT', 'ACCEPTED')
              AND o.order_status IN ('DISPATCHED', 'ACCEPTED', 'IN_SERVICE', 'PENDING_CONFIRM')
            <choose>
              <when test="communityIds != null and !communityIds.isEmpty()">
                AND o.community_id IN
                <foreach item="cid" collection="communityIds" open="(" separator="," close=")">
                  #{cid}
                </foreach>
              </when>
              <otherwise>
                AND 1 = 0
              </otherwise>
            </choose>
            GROUP BY d.staff_id, s.staff_name, s.avg_rating
            ORDER BY orderCount DESC, s.avg_rating DESC, d.staff_id ASC
            LIMIT #{limit}
            </script>
            """)
    List<StaffLoadRow> selectStaffLoadTop(@Param("communityIds") List<Long> communityIds,
                                          @Param("limit") int limit);

    /**
     * 统计满意度 1-5 星分布（未出现的星级桶由 Service 层补 0）
     */
    @Select("""
            <script>
            SELECT e.overall_score AS score,
                   COUNT(*) AS cnt
            FROM service_evaluation e
            INNER JOIN service_order o ON e.order_id = o.id AND o.deleted = 0
            WHERE e.deleted = 0
            <choose>
              <when test="communityIds != null and !communityIds.isEmpty()">
                AND o.community_id IN
                <foreach item="cid" collection="communityIds" open="(" separator="," close=")">
                  #{cid}
                </foreach>
              </when>
              <otherwise>
                AND 1 = 0
              </otherwise>
            </choose>
            GROUP BY e.overall_score
            ORDER BY e.overall_score ASC
            </script>
            """)
    List<ScoreCountRow> selectSatisfactionDistribution(@Param("communityIds") List<Long> communityIds);

    /**
     * 按绑定社区对比统计订单总数、完成数与平均满意度（仅 AREA_ADMIN 调用；独立子查询避免多表直连行数膨胀）
     */
    @Select("""
            <script>
            SELECT c.id AS communityId,
                   c.community_name AS communityName,
                   COALESCE(os.order_count, 0) AS orderCount,
                   COALESCE(os.completed_count, 0) AS completedCount,
                   es.avg_satisfaction AS avgSatisfaction
            FROM community_info c
            LEFT JOIN (
                SELECT community_id,
                       COUNT(*) AS order_count,
                       COALESCE(SUM(CASE WHEN order_status IN ('COMPLETED', 'EVALUATED') THEN 1 ELSE 0 END), 0) AS completed_count
                FROM service_order
                WHERE deleted = 0
                GROUP BY community_id
            ) os ON os.community_id = c.id
            LEFT JOIN (
                SELECT o.community_id,
                       AVG(e.overall_score) AS avg_satisfaction
                FROM service_evaluation e
                INNER JOIN service_order o ON e.order_id = o.id AND o.deleted = 0
                WHERE e.deleted = 0
                GROUP BY o.community_id
            ) es ON es.community_id = c.id
            WHERE c.deleted = 0
            <choose>
              <when test="communityIds != null and !communityIds.isEmpty()">
                AND c.id IN
                <foreach item="cid" collection="communityIds" open="(" separator="," close=")">
                  #{cid}
                </foreach>
              </when>
              <otherwise>
                AND 1 = 0
              </otherwise>
            </choose>
            ORDER BY orderCount DESC, c.id ASC
            </script>
            """)
    List<CommunityCompareRow> selectCommunityComparison(@Param("communityIds") List<Long> communityIds);

    /**
     * 查询最新 N 条指定状态的待办订单预览（按创建时间倒序）
     */
    @Select("""
            <script>
            SELECT o.id AS orderId,
                   o.order_no AS orderNo,
                   COALESCE(e.name, '未知老人') AS elderName,
                   COALESCE(i.item_name, '未知服务') AS serviceItemName,
                   o.create_time AS createTime
            FROM service_order o
            LEFT JOIN elder_profile e ON o.elder_id = e.id
            LEFT JOIN service_item i ON o.service_item_id = i.id
            WHERE o.deleted = 0
              AND o.order_status = #{orderStatus}
            <choose>
              <when test="communityIds != null and !communityIds.isEmpty()">
                AND o.community_id IN
                <foreach item="cid" collection="communityIds" open="(" separator="," close=")">
                  #{cid}
                </foreach>
              </when>
              <otherwise>
                AND 1 = 0
              </otherwise>
            </choose>
            ORDER BY o.create_time DESC, o.id DESC
            LIMIT #{limit}
            </script>
            """)
    List<PendingPreviewRow> selectPendingPreview(@Param("communityIds") List<Long> communityIds,
                                                 @Param("orderStatus") String orderStatus,
                                                 @Param("limit") int limit);

    @Data
    class MonthOrderStatsRow {
        private long monthOrderCount;
        private long monthCompletedCount;
    }

    @Data
    class DailyTrendRow {
        private String statDate;
        private long total;
        private long completed;
    }

    @Data
    class CategoryCountRow {
        private String category;
        private long cnt;
    }

    @Data
    class StaffLoadRow {
        private Long staffId;
        private String staffName;
        private long orderCount;
        private BigDecimal avgRating;
    }

    @Data
    class ScoreCountRow {
        private int score;
        private long cnt;
    }

    @Data
    class CommunityCompareRow {
        private Long communityId;
        private String communityName;
        private long orderCount;
        private long completedCount;
        private BigDecimal avgSatisfaction;
    }

    @Data
    class PendingPreviewRow {
        private Long orderId;
        private String orderNo;
        private String elderName;
        private String serviceItemName;
        private LocalDateTime createTime;
    }
}
