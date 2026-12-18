package com.yilin.elderlycare.module.staff.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.staff.entity.StaffSchedule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;

/**
 * 服务人员排班 Mapper
 */
@Mapper
public interface StaffScheduleMapper extends BaseMapper<StaffSchedule> {

    /**
     * 按唯一键 (staff_id, work_date, shift_slot) 查询记录（不过滤逻辑删除标记，用于冲突检查与恢复）
     */
    @Select("""
            SELECT id, staff_id, community_id, work_date, shift_slot, max_orders,
                   booked_orders, schedule_status, version, create_time, update_time, deleted
            FROM staff_schedule
            WHERE staff_id = #{staffId}
              AND work_date = #{workDate}
              AND shift_slot = #{shiftSlot}
            LIMIT 1
            """)
    StaffSchedule selectAnyByUniqueKey(@Param("staffId") Long staffId,
                                       @Param("workDate") LocalDate workDate,
                                       @Param("shiftSlot") String shiftSlot);

    /**
     * 批量预加载人员在日期区间内的全部排班记录（含已逻辑删除记录，用于批量排班去重与恢复）
     */
    @Select("""
            <script>
            SELECT id, staff_id, community_id, work_date, shift_slot, max_orders,
                   booked_orders, schedule_status, version, create_time, update_time, deleted
            FROM staff_schedule
            WHERE work_date &gt;= #{dateFrom}
              AND work_date &lt;= #{dateTo}
              AND staff_id IN
              <foreach collection="staffIds" item="sid" open="(" separator="," close=")">
                #{sid}
              </foreach>
            </script>
            """)
    List<StaffSchedule> selectAnyByStaffIdsAndDateRange(@Param("staffIds") List<Long> staffIds,
                                                        @Param("dateFrom") LocalDate dateFrom,
                                                        @Param("dateTo") LocalDate dateTo);

    /**
     * 原位恢复已逻辑删除的空闲排班记录，避免触发唯一键 uk_staff_date_slot 冲突
     */
    @Update("""
            UPDATE staff_schedule
            SET deleted = 0,
                community_id = #{communityId},
                max_orders = #{maxOrders},
                booked_orders = 0,
                schedule_status = 'AVAILABLE',
                version = version + 1,
                update_time = NOW()
            WHERE id = #{id}
              AND deleted = 1
            """)
    int restoreDeletedSchedule(@Param("id") Long id,
                               @Param("communityId") Long communityId,
                               @Param("maxOrders") Integer maxOrders);

    /**
     * 派单占单（原子递增已占单数，防超卖并发；先判满额状态再递增以符合 MySQL 从左到右 SET 求值顺序）
     */
    @Update("""
            UPDATE staff_schedule
            SET schedule_status = CASE WHEN booked_orders + 1 >= max_orders THEN 'FULL' ELSE schedule_status END,
                booked_orders = booked_orders + 1,
                version = version + 1,
                update_time = NOW()
            WHERE id = #{scheduleId}
              AND deleted = 0
              AND schedule_status = 'AVAILABLE'
              AND booked_orders < max_orders
            """)
    int incrementBookedOrdersAtomically(@Param("scheduleId") Long scheduleId);

    /**
     * 拒单释放排班（原子递减已占单数；若从满额降为未满则恢复 AVAILABLE）
     */
    @Update("""
            UPDATE staff_schedule
            SET schedule_status = CASE WHEN schedule_status = 'FULL' AND GREATEST(booked_orders - 1, 0) < max_orders THEN 'AVAILABLE' ELSE schedule_status END,
                booked_orders = GREATEST(booked_orders - 1, 0),
                version = version + 1,
                update_time = NOW()
            WHERE id = #{scheduleId}
              AND deleted = 0
              AND booked_orders > 0
            """)
    int decrementBookedOrdersAtomically(@Param("scheduleId") Long scheduleId);

    /**
     * 原子条件软删除空闲排班（防止与并发派单占单产生 TOCTOU 竞态）
     */
    @Update("""
            UPDATE staff_schedule
            SET deleted = 1,
                version = version + 1,
                update_time = NOW()
            WHERE id = #{id}
              AND deleted = 0
              AND booked_orders = 0
              AND version = #{version}
            """)
    int softDeleteIfIdleAtomically(@Param("id") Long id, @Param("version") Integer version);

    /**
     * 统计服务人员今天及以后尚有占单的排班数量（防止带占单跨社区调岗或删除账号）
     */
    @Select("""
            SELECT COUNT(*)
            FROM staff_schedule
            WHERE staff_id = #{staffId}
              AND work_date >= #{today}
              AND booked_orders > 0
              AND deleted = 0
            """)
    long countFutureBookedSchedules(@Param("staffId") Long staffId,
                                    @Param("today") LocalDate today);

    /**
     * 跨社区调岗时同步更新人员未过期且无占单排班的所属社区ID
     */
    @Update("""
            UPDATE staff_schedule
            SET community_id = #{communityId},
                update_time = NOW()
            WHERE staff_id = #{staffId}
              AND work_date >= #{today}
              AND booked_orders = 0
              AND deleted = 0
            """)
    int updateFutureSchedulesCommunity(@Param("staffId") Long staffId,
                                       @Param("communityId") Long communityId,
                                       @Param("today") LocalDate today);

    /**
     * 按社区分批关闭过期且无占单的空闲排班（单次上限 limit 条，默认 500）
     */
    @Update("""
            UPDATE staff_schedule
            SET schedule_status = 'OFF',
                version = version + 1,
                update_time = NOW()
            WHERE community_id = #{communityId}
              AND work_date < #{today}
              AND schedule_status = 'AVAILABLE'
              AND booked_orders = 0
              AND deleted = 0
            LIMIT #{limit}
            """)
    int closeExpiredIdleSchedulesByCommunity(@Param("communityId") Long communityId,
                                             @Param("today") LocalDate today,
                                             @Param("limit") int limit);
}
