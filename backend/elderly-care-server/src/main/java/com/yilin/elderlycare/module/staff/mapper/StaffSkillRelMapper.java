package com.yilin.elderlycare.module.staff.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.staff.dto.StaffSkillVO;
import com.yilin.elderlycare.module.staff.entity.StaffSkillRel;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 服务人员-技能关联 Mapper
 */
@Mapper
public interface StaffSkillRelMapper extends BaseMapper<StaffSkillRel> {

    /**
     * 查询单个服务人员的技能标签列表
     */
    @Select("""
            SELECT r.staff_id,
                   r.skill_id,
                   s.skill_code,
                   s.skill_name,
                   r.cert_level
            FROM staff_skill_rel r
            INNER JOIN service_skill s ON s.id = r.skill_id
            WHERE r.staff_id = #{staffId}
              AND s.deleted = 0
            ORDER BY r.id ASC
            """)
    List<StaffSkillVO> selectSkillsByStaffId(@Param("staffId") Long staffId);

    /**
     * 批量查询多个服务人员的技能标签列表（消除分页组装 N+1 查询）
     */
    @Select("""
            <script>
            SELECT r.staff_id,
                   r.skill_id,
                   s.skill_code,
                   s.skill_name,
                   r.cert_level
            FROM staff_skill_rel r
            INNER JOIN service_skill s ON s.id = r.skill_id
            WHERE s.deleted = 0
              AND r.staff_id IN
              <foreach collection="staffIds" item="sid" open="(" separator="," close=")">
                #{sid}
              </foreach>
            ORDER BY r.id ASC
            </script>
            """)
    List<StaffSkillVO> selectSkillsByStaffIds(@Param("staffIds") List<Long> staffIds);
}
