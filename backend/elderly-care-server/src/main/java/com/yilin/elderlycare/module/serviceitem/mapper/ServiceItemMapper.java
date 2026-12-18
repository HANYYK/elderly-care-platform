package com.yilin.elderlycare.module.serviceitem.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.serviceitem.dto.SkillOptionVO;
import com.yilin.elderlycare.module.serviceitem.entity.ServiceItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 社区养老服务项目 Mapper
 */
@Mapper
public interface ServiceItemMapper extends BaseMapper<ServiceItem> {

    /**
     * 查询指定前缀的已有项目编码列表（含已逻辑删除记录，Java 侧取纯数字最大值避免字典序截断）
     */
    @Select("""
            SELECT item_code
            FROM service_item
            WHERE item_code LIKE CONCAT(#{prefix}, '%')
            """)
    List<String> selectCodesByPrefix(@Param("prefix") String prefix);

    /**
     * 按项目编码全表精确查重（含已逻辑删除记录）
     */
    @Select("""
            SELECT COUNT(*)
            FROM service_item
            WHERE item_code = #{itemCode}
            """)
    long countAllByItemCode(@Param("itemCode") String itemCode);

    /**
     * 校验指定技能编码在技能字典中是否启用存在
     */
    @Select("""
            SELECT COUNT(*)
            FROM service_skill
            WHERE skill_code = #{skillCode}
              AND status = 1
              AND deleted = 0
            """)
    long countEnabledSkillByCode(@Param("skillCode") String skillCode);

    /**
     * 查询全部启用中的服务技能字典（用于管理端下拉与展示）
     */
    @Select("""
            SELECT skill_code, skill_name
            FROM service_skill
            WHERE status = 1
              AND deleted = 0
            ORDER BY id ASC
            """)
    List<SkillOptionVO> selectEnabledSkills();

    /**
     * 查询全量未删除技能名称映射（含已停用，用于历史项目名称回显）
     */
    @Select("""
            SELECT skill_code, skill_name
            FROM service_skill
            WHERE deleted = 0
            ORDER BY id ASC
            """)
    List<SkillOptionVO> selectAllSkillOptions();

    /**
     * 统计服务项目当前关联的待审核或待派单订单数
     */
    @Select("""
            SELECT COUNT(*)
            FROM service_order
            WHERE service_item_id = #{itemId}
              AND deleted = 0
              AND order_status IN ('PENDING_REVIEW', 'PENDING_DISPATCH')
            """)
    long countPendingOrdersByItemId(@Param("itemId") Long itemId);

    /**
     * 统计服务项目当前关联的未终结订单数（删除前校验）
     */
    @Select("""
            SELECT COUNT(*)
            FROM service_order
            WHERE service_item_id = #{itemId}
              AND deleted = 0
              AND order_status NOT IN ('COMPLETED', 'EVALUATED', 'CANCELLED', 'REVIEW_REJECTED')
            """)
    long countActiveOrdersByItemId(@Param("itemId") Long itemId);
}
