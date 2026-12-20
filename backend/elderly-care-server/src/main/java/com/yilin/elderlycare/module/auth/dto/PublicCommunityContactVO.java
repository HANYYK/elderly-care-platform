package com.yilin.elderlycare.module.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 公开社区服务台联系方式视图（供移动端登录帮助弹窗使用，不含敏感内部字段）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicCommunityContactVO {

    private Long id;
    private String communityName;
    private String contactName;
    private String contactPhone;
}
