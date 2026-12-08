package com.yilin.elderlycare.module.staff.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 服务人员排班响应视图对象
 */
@Data
public class StaffScheduleVO {

    private Long id;
    private Long staffId;
    private String staffCode;
    private String staffName;
    private String jobTitle;
    private Long communityId;
    private String communityName;
    private LocalDate workDate;
    private String shiftSlot;
    private Integer maxOrders;
    private Integer bookedOrders;
    private String scheduleStatus;
    private Integer version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
