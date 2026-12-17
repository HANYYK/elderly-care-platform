package com.yilin.elderlycare.module.auth.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 当前登录用户档案与权限信息响应
 */
@Data
@Builder
public class UserProfileResponse {

    private Long id;
    private String username;
    private String realName;
    private String phone;
    private Long communityId;
    private String communityName;
    private List<Long> boundCommunityIds;
    private String userType;
    private LocalDateTime lastLoginTime;
    private List<String> roles;
    private List<String> permissions;
}
