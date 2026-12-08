package com.yilin.elderlycare.module.staff.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 服务人员排班实体（含乐观锁版本号）
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("staff_schedule")
public class StaffSchedule extends BaseEntity {

    /** 服务人员ID */
    private Long staffId;

    /** 所属社区ID */
    private Long communityId;

    /** 排班日期 */
    private LocalDate workDate;

    /** 班次时段：MORNING/AFTERNOON/EVENING */
    private String shiftSlot;

    /** 该时段最大可接单数 */
    private Integer maxOrders;

    /** 当前已占单数（仅在派单/拒单流程内部原子变更） */
    private Integer bookedOrders;

    /** 排班状态：AVAILABLE/FULL/OFF */
    private String scheduleStatus;

    /** 乐观锁版本号 */
    @Version
    private Integer version;
}
