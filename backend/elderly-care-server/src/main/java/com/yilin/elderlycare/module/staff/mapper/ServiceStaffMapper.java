package com.yilin.elderlycare.module.staff.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 社区服务人员 Mapper
 */
@Mapper
public interface ServiceStaffMapper extends BaseMapper<ServiceStaff> {

    /**
     * 查询指定前缀的已有工号列表（包含已逻辑删除记录，避免唯一键冲突且不限制3位上限）
     */
    @Select("""
            SELECT staff_code
            FROM service_staff
            WHERE staff_code LIKE CONCAT(#{prefix}, '%')
            """)
    List<String> selectCodesByPrefix(@Param("prefix") String prefix);

    /**
     * 原子重算服务人员综合评分（消除并发评价覆盖与累计舍入漂移）
     */
    @Update("""
            UPDATE service_staff
            SET avg_rating = COALESCE(
                    (SELECT ROUND(AVG(overall_score), 2)
                     FROM service_evaluation
                     WHERE staff_id = #{staffId}
                       AND deleted = 0),
                    5.00
                ),
                update_time = NOW()
            WHERE id = #{staffId}
              AND deleted = 0
            """)
    int recalculateAvgRating(@Param("staffId") Long staffId);

    /**
     * 根据技能编码查询关联的服务人员ID集合
     */
    @Select("""
            SELECT DISTINCT r.staff_id
            FROM staff_skill_rel r
            INNER JOIN service_skill s ON s.id = r.skill_id
            WHERE s.skill_code = #{skillCode}
              AND s.deleted = 0
            """)
    List<Long> selectStaffIdsBySkillCode(@Param("skillCode") String skillCode);
}
