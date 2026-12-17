package com.yilin.elderlycare.module.emergency.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.module.emergency.entity.EmergencyEvent;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 紧急事件数据访问层（含按严重程度优先排序分页与社区站内通知批量写入）
 */
@Mapper
public interface EmergencyEventMapper extends BaseMapper<EmergencyEvent> {

    /**
     * 管理端分页查询紧急事件：
     * 排序规则：未结案（REPORTED/DISPATCHED/PROCESSING）排在已结案前面；
     * 未结案内部按 severity_level 降序（HIGH -> MEDIUM -> LOW）+ 上报时间 create_time 升序；
     * 已结案内部按上报时间倒序。
     */
    @Select("""
            <script>
            SELECT id, event_no, community_id, elder_id, reporter_user_id,
                   event_type, severity_level, location_text, description,
                   event_status, handler_user_id, handled_at, handle_result, resolved_at,
                   create_time, update_time, deleted
            FROM emergency_event
            WHERE deleted = 0
              <choose>
                <when test="communityIds != null and !communityIds.isEmpty()">
                  AND community_id IN
                  <foreach item="cid" collection="communityIds" open="(" separator="," close=")">
                    #{cid}
                  </foreach>
                </when>
                <otherwise>
                  AND 1 = 0
                </otherwise>
              </choose>
              <if test="eventStatus != null and eventStatus != ''">
                AND event_status = #{eventStatus}
              </if>
              <if test="severityLevel != null and severityLevel != ''">
                AND severity_level = #{severityLevel}
              </if>
              <if test="startTime != null">
                AND create_time &gt;= #{startTime}
              </if>
              <if test="endTimeExclusive != null">
                AND create_time &lt; #{endTimeExclusive}
              </if>
            ORDER BY
              CASE WHEN event_status IN ('RESOLVED', 'FALSE_ALARM') THEN 1 ELSE 0 END ASC,
              CASE WHEN event_status IN ('RESOLVED', 'FALSE_ALARM') THEN 0
                   WHEN severity_level = 'HIGH' THEN 1
                   WHEN severity_level = 'MEDIUM' THEN 2
                   ELSE 3 END ASC,
              CASE WHEN event_status IN ('RESOLVED', 'FALSE_ALARM') THEN NULL ELSE create_time END ASC,
              create_time DESC,
              id DESC
            </script>
            """)
    IPage<EmergencyEvent> selectEmergencyPage(Page<EmergencyEvent> page,
                                              @Param("communityIds") List<Long> communityIds,
                                              @Param("eventStatus") String eventStatus,
                                              @Param("severityLevel") String severityLevel,
                                              @Param("startTime") LocalDateTime startTime,
                                              @Param("endTimeExclusive") LocalDateTime endTimeExclusive);

    /**
     * 紧急事件上报成功后，直接批量向所属社区全部在用 DISPATCHER 写入 EMERGENCY 站内通知
     */
    @Insert("""
            INSERT INTO sys_notification (receiver_user_id, notify_type, title, content, biz_id, is_read, deleted)
            SELECT DISTINCT u.id, 'EMERGENCY', #{title}, #{content}, #{bizId}, 0, 0
            FROM sys_user u
            INNER JOIN sys_user_role ur ON ur.user_id = u.id
            INNER JOIN sys_role r ON r.id = ur.role_id
            WHERE u.community_id = #{communityId}
              AND u.status = 1
              AND u.deleted = 0
              AND r.role_code = 'DISPATCHER'
              AND r.status = 1
              AND r.deleted = 0
            """)
    int insertEmergencyNotificationsForCommunityStaff(@Param("communityId") Long communityId,
                                                      @Param("title") String title,
                                                      @Param("content") String content,
                                                      @Param("bizId") Long bizId);

    /**
     * 原子条件受理紧急事件（仅 REPORTED 状态可流转至 PROCESSING，防止并发受理覆盖）
     */
    @Update("""
            UPDATE emergency_event
            SET event_status = 'PROCESSING',
                handler_user_id = #{handlerUserId},
                handled_at = #{handledAt},
                update_time = NOW()
            WHERE id = #{id}
              AND event_status = 'REPORTED'
              AND deleted = 0
            """)
    int handleEmergencyAtomically(@Param("id") Long id,
                                  @Param("handlerUserId") Long handlerUserId,
                                  @Param("handledAt") LocalDateTime handledAt);

    /**
     * 原子条件结案紧急事件（仅 PROCESSING 状态可结案，防止并发结案覆盖）
     */
    @Update("""
            UPDATE emergency_event
            SET event_status = #{resultStatus},
                handle_result = #{handleResult},
                resolved_at = #{resolvedAt},
                update_time = NOW()
            WHERE id = #{id}
              AND event_status = 'PROCESSING'
              AND deleted = 0
            """)
    int resolveEmergencyAtomically(@Param("id") Long id,
                                   @Param("resultStatus") String resultStatus,
                                   @Param("handleResult") String handleResult,
                                   @Param("resolvedAt") LocalDateTime resolvedAt);
}
