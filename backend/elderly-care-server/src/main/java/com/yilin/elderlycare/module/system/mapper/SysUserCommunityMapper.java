package com.yilin.elderlycare.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.system.entity.SysUserCommunity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 用户-社区多对多绑定关系 Mapper
 */
@Mapper
public interface SysUserCommunityMapper extends BaseMapper<SysUserCommunity> {

    /**
     * 查询用户已绑定的有效社区 ID 列表（按社区ID升序）
     */
    @Select("""
            SELECT uc.community_id
            FROM sys_user_community uc
            INNER JOIN community_info c ON uc.community_id = c.id
            WHERE uc.user_id = #{userId}
              AND uc.deleted = 0
              AND c.deleted = 0
            ORDER BY uc.community_id ASC
            """)
    List<Long> selectCommunityIdsByUserId(@Param("userId") Long userId);

    /**
     * 查询绑定到指定社区集合的去重用户 ID 列表
     */
    @Select("""
            <script>
            SELECT DISTINCT uc.user_id
            FROM sys_user_community uc
            WHERE uc.deleted = 0
              AND uc.community_id IN
              <foreach item="cid" collection="communityIds" open="(" separator="," close=")">
                #{cid}
              </foreach>
            </script>
            """)
    List<Long> selectUserIdsByCommunityIds(@Param("communityIds") List<Long> communityIds);
}
