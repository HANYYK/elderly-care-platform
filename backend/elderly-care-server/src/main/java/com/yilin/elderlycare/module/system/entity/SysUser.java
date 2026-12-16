package com.yilin.elderlycare.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 系统用户实体
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class SysUser extends BaseEntity {

    private String username;
    @JsonIgnore
    private String passwordHash;
    private String realName;
    private String phone;
    private Integer gender;
    private String avatarUrl;
    private Long communityId;
    private String userType;
    private Integer status;
    private Integer tokenVersion;
    private LocalDateTime lastLoginTime;
}
