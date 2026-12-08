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
}
