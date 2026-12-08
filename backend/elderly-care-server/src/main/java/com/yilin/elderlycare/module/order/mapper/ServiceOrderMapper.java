package com.yilin.elderlycare.module.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 养老服务订单 Mapper
 */
@Mapper
public interface ServiceOrderMapper extends BaseMapper<ServiceOrder> {

    /**
     * 按订单号全表查重（含已逻辑删除记录，避免唯一键冲突）
     */
    @Select("""
            SELECT COUNT(*)
            FROM service_order
            WHERE order_no = #{orderNo}
            """)
    long countAllByOrderNo(@Param("orderNo") String orderNo);

    /**
     * 校验家属账号与指定老人是否已审核绑定通过
     */
    @Select("""
            SELECT COUNT(*)
            FROM family_relation
            WHERE elder_id = #{elderId}
              AND family_user_id = #{familyUserId}
              AND bind_status = 'APPROVED'
              AND deleted = 0
            """)
    long countApprovedFamilyRelation(@Param("elderId") Long elderId,
                                     @Param("familyUserId") Long familyUserId);

    /**
     * 查询家属账号已审批通过绑定的老人档案ID列表
     */
    @Select("""
            SELECT elder_id
            FROM family_relation
            WHERE family_user_id = #{familyUserId}
              AND bind_status = 'APPROVED'
              AND deleted = 0
            """)
    List<Long> selectApprovedElderIdsByFamilyUserId(@Param("familyUserId") Long familyUserId);

    /**
     * 查询登录老人账号关联的老人档案ID
     */
    @Select("""
            SELECT id
            FROM elder_profile
            WHERE user_id = #{userId}
              AND deleted = 0
            LIMIT 1
            """)
    Long selectElderIdByUserId(@Param("userId") Long userId);

    /**
     * 根据老人姓名关键字模糊匹配老人档案ID集合
     */
    @Select("""
            SELECT id
            FROM elder_profile
            WHERE deleted = 0
              AND name LIKE CONCAT('%', #{keyword}, '%')
            """)
    List<Long> selectElderIdsByNameLike(@Param("keyword") String keyword);

    /**
     * 取消订单时同步把未终结的派单记录置为 CANCELLED
     */
    @Update("""
            UPDATE order_dispatch
            SET dispatch_status = 'CANCELLED',
                update_time = NOW()
            WHERE order_id = #{orderId}
              AND deleted = 0
              AND dispatch_status IN ('PENDING_ACCEPT', 'ACCEPTED')
            """)
    int cancelActiveDispatchesByOrderId(@Param("orderId") Long orderId);
}
