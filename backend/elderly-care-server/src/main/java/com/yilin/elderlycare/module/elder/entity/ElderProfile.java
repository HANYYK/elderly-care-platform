package com.yilin.elderlycare.module.elder.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 老年人基础信息档案实体
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("elder_profile")
public class ElderProfile extends BaseEntity {

    private Long userId;
    private Long communityId;
    private String elderCode;
    private String name;
    private Integer gender;
    private LocalDate birthDate;
    private String idCardMasked;
    private String phone;
    private String address;
    private String livingStatus;
    private String careLevel;
    private String healthTags;
    private String emergencyContactName;
    private String emergencyContactPhone;
    private Integer status;
}
