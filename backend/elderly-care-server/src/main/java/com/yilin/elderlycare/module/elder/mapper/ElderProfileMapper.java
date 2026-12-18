package com.yilin.elderlycare.module.elder.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 老人档案 Mapper
 */
@Mapper
public interface ElderProfileMapper extends BaseMapper<ElderProfile> {

    /**
     * 统计指定老人尚未结束的进行中订单数量（防止删除仍在履约中的老人档案）
     */
    @Select("""
            SELECT COUNT(*)
            FROM service_order
            WHERE elder_id = #{elderId}
              AND deleted = 0
              AND order_status NOT IN ('COMPLETED', 'EVALUATED', 'CANCELLED', 'REVIEW_REJECTED')
            """)
    long countActiveOrdersByElderId(@Param("elderId") Long elderId);

    /**
     * 逻辑删除老人档案前清空可空 user_id，防止物理唯一索引 uk_elder_user_id 永久锁死账号重绑
     */
    @Update("""
            UPDATE elder_profile
            SET user_id = NULL,
                update_time = NOW()
            WHERE id = #{id}
              AND deleted = 0
            """)
    int clearUserIdBeforeDelete(@Param("id") Long id);

    /**
     * 查询指定前缀的已有档案编号列表（包含已逻辑删除记录，Java 侧取纯数字最大值避免字典序截断）
     */
    @Select("""
            SELECT elder_code
            FROM elder_profile
            WHERE elder_code LIKE CONCAT(#{prefix}, '%')
            """)
    List<String> selectCodesByPrefix(@Param("prefix") String prefix);

    /**
     * 按档案编号精确查重（包含已逻辑删除记录，对齐数据库唯一约束）
     */
    @Select("""
            SELECT COUNT(*)
            FROM elder_profile
            WHERE elder_code = #{elderCode}
            """)
    long countAllByElderCode(@Param("elderCode") String elderCode);

    /**
     * 查询家属账号已审核通过的绑定老人ID列表
     */
    @Select("""
            SELECT elder_id
            FROM family_relation
            WHERE family_user_id = #{familyUserId}
              AND bind_status = 'APPROVED'
              AND deleted = 0
            """)
    List<Long> selectApprovedElderIdsByFamilyUserId(@Param("familyUserId") Long familyUserId);
}
