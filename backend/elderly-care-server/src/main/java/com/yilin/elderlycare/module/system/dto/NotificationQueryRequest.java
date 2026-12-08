package com.yilin.elderlycare.module.system.dto;

import lombok.Data;

/**
 * 站内通知分页查询参数
 */
@Data
public class NotificationQueryRequest {

    private long pageNum = 1;
    private long pageSize = 10;

    /** 已读状态筛选：0-未读，1-已读（为空表示全部） */
    private Integer isRead;

    /** 通知类型筛选：ORDER / DISPATCH / EMERGENCY / SYSTEM */
    private String notifyType;
}
