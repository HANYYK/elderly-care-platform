package com.yilin.elderlycare.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户与社区多对多绑定关系实体（区域管理员 AREA_ADMIN 适用）
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user_community")
public class SysUserCommunity extends BaseEntity {

    private Long userId;
    private Long communityId;
}
