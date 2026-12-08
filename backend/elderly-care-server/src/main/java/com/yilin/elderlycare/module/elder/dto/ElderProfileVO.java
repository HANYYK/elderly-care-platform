package com.yilin.elderlycare.module.elder.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 老人档案展示对象
 */
@Data
public class ElderProfileVO {

    private Long id;
    private Long userId;
    private Long communityId;
    private String communityName;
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
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
