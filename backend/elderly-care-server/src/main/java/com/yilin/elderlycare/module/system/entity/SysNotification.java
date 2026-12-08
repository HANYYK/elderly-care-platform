package com.yilin.elderlycare.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 站内通知消息实体
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_notification")
public class SysNotification extends BaseEntity {

    /** 接收用户ID */
    private Long receiverUserId;

    /** 通知类型：ORDER / DISPATCH / EMERGENCY / SYSTEM */
    private String notifyType;

    /** 通知标题 */
    private String title;

    /** 通知正文 */
    private String content;

    /** 关联业务主键ID（订单ID、紧急事件ID等） */
    private Long bizId;

    /** 是否已读：0-未读，1-已读 */
    private Integer isRead;

    /** 阅读时间 */
    private LocalDateTime readTime;
}
