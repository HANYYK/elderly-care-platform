package com.yilin.elderlycare.module.system.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户管理列表与详情展示对象（不包含密码密文）
 */
@Data
public class UserVO {

    private Long id;
    private String username;
    private String realName;
    private String phone;
    private Integer gender;
    private Long communityId;
    private String communityName;
    private String userType;
    private Integer status;
    private LocalDateTime lastLoginTime;
    private LocalDateTime createTime;
    private List<Long> roleIds;
    private List<String> roleCodes;
    private List<String> roleNames;
}
