package com.yilin.elderlycare.module.staff.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * 服务人员档案响应视图对象（含所属社区与技能列表）
 */
@Data
public class StaffVO {

    private Long id;
    private Long userId;
    private Long communityId;
    private String communityName;
    private String staffCode;
    private String staffName;
    private String phone;
    private Integer gender;
    private String jobTitle;
    private Integer workYears;
    private BigDecimal avgRating;
    private String serviceStatus;
    private List<StaffSkillVO> skills = Collections.emptyList();
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
