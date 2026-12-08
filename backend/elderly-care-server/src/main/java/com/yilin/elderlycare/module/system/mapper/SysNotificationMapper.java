package com.yilin.elderlycare.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.system.entity.SysNotification;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * 站内通知消息数据访问层
 */
@Mapper
public interface SysNotificationMapper extends BaseMapper<SysNotification> {

    /**
     * 一键将指定接收人的全部未读站内通知标记为已读
     */
    @Update("""
            UPDATE sys_notification
            SET is_read = 1,
                read_time = #{readTime},
                update_time = #{readTime}
            WHERE receiver_user_id = #{receiverUserId}
              AND is_read = 0
              AND deleted = 0
            """)
    int markAllReadByReceiver(@Param("receiverUserId") Long receiverUserId,
                              @Param("readTime") LocalDateTime readTime);
}
