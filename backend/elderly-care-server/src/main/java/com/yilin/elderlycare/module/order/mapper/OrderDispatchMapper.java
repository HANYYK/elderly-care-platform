package com.yilin.elderlycare.module.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * 服务订单派单记录 Mapper
 */
@Mapper
public interface OrderDispatchMapper extends BaseMapper<OrderDispatch> {

    /**
     * 派单超时原子条件回退（仅当仍为 PENDING_ACCEPT 时置为 REASSIGNED，保障定时任务幂等与并发安全）
     */
    @Update("""
            UPDATE order_dispatch
            SET dispatch_status = 'REASSIGNED',
                responded_at = #{respondedAt},
                reject_reason = '派单超时未响应',
                update_time = NOW()
            WHERE id = #{dispatchId}
              AND dispatch_status = 'PENDING_ACCEPT'
              AND deleted = 0
            """)
    int markDispatchTimeoutReassigned(@Param("dispatchId") Long dispatchId,
                                      @Param("respondedAt") LocalDateTime respondedAt);

    /**
     * 调度员人工改派原子条件更新（仅 PENDING_ACCEPT 可置为 REASSIGNED，保障并发改派/接单安全）
     */
    @Update("""
            UPDATE order_dispatch
            SET dispatch_status = 'REASSIGNED',
                responded_at = #{respondedAt},
                reject_reason = #{reason},
                update_time = NOW()
            WHERE id = #{dispatchId}
              AND dispatch_status = 'PENDING_ACCEPT'
              AND deleted = 0
            """)
    int markDispatchManualReassigned(@Param("dispatchId") Long dispatchId,
                                     @Param("respondedAt") LocalDateTime respondedAt,
                                     @Param("reason") String reason);

    /**
     * 统计服务人员当前仍在进行中的已接单派单数量（用于调岗与删号前置校验）
     */
    @Select("""
            SELECT COUNT(*)
            FROM order_dispatch d
            INNER JOIN service_order o ON d.order_id = o.id
            WHERE d.staff_id = #{staffId}
              AND d.deleted = 0
              AND d.dispatch_status = 'ACCEPTED'
              AND o.deleted = 0
              AND o.order_status NOT IN ('COMPLETED', 'EVALUATED', 'CANCELLED', 'REVIEW_REJECTED')
            """)
    long countActiveAcceptedDispatchesByStaffId(@Param("staffId") Long staffId);
}
