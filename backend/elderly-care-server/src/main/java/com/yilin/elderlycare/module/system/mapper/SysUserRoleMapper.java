package com.yilin.elderlycare.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.system.entity.SysUserRole;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 用户-角色关联 Mapper
 */
@Mapper
public interface SysUserRoleMapper extends BaseMapper<SysUserRole> {

    @Select("SELECT role_id FROM sys_user_role WHERE user_id = #{userId}")
    List<Long> selectRoleIdsByUserId(@Param("userId") Long userId);

    @Select("""
            SELECT ur.role_id AS roleId, COUNT(*) AS userCount
            FROM sys_user_role ur
            INNER JOIN sys_user u ON ur.user_id = u.id
            WHERE u.deleted = 0
            GROUP BY ur.role_id
            """)
    List<Map<String, Object>> countUsersByRole();
}
