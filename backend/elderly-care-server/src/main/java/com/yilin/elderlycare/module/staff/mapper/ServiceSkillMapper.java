package com.yilin.elderlycare.module.staff.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.staff.entity.ServiceSkill;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 服务技能标签字典 Mapper
 */
@Mapper
public interface ServiceSkillMapper extends BaseMapper<ServiceSkill> {

    /**
     * 全表按技能编码查重（含已逻辑删除记录）
     */
    @Select("""
            SELECT COUNT(*)
            FROM service_skill
            WHERE skill_code = #{skillCode}
            """)
    long countAllBySkillCode(@Param("skillCode") String skillCode);

    /**
     * 全表按技能编码查重（排除指定ID）
     */
    @Select("""
            SELECT COUNT(*)
            FROM service_skill
            WHERE skill_code = #{skillCode}
              AND id <> #{excludeId}
            """)
    long countAllBySkillCodeExcludeId(@Param("skillCode") String skillCode, @Param("excludeId") Long excludeId);

    /**
     * 统计未删除服务项目中引用该技能编码的数量
     */
    @Select("""
            SELECT COUNT(*)
            FROM service_item
            WHERE required_skill_code = #{skillCode}
              AND deleted = 0
            """)
    long countServiceItemRefsBySkillCode(@Param("skillCode") String skillCode);

    /**
     * 统计人员技能关联表中引用该技能ID的数量
     */
    @Select("""
            SELECT COUNT(*)
            FROM staff_skill_rel
            WHERE skill_id = #{skillId}
            """)
    long countStaffRelRefsBySkillId(@Param("skillId") Long skillId);
}
