package com.yilin.elderlycare.module.staff.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 社区服务人员 Mapper
 */
@Mapper
public interface ServiceStaffMapper extends BaseMapper<ServiceStaff> {

    /**
     * 查询指定前缀+3位流水号中的最大工号（包含已逻辑删除记录，避免唯一键冲突）
     */
    @Select("""
            SELECT MAX(staff_code)
            FROM service_staff
            WHERE staff_code REGEXP CONCAT('^', #{prefix}, '[0-9]{3}$')
            """)
    String selectMaxSeqCodeByPrefix(@Param("prefix") String prefix);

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
