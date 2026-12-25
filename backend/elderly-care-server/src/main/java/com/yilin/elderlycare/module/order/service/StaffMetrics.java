package com.yilin.elderlycare.module.order.service;

import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.math.*;
import java.util.*;

@Component
@RequiredArgsConstructor
public class StaffMetrics {
    private final JdbcTemplate jdbc;

    public record Stats(int capacity, int load, int reserved, int familiar, int rated, int points,
                        int visits, int punctual, int accepted, int decisions) {
        public Map<String,BigDecimal> scores(double quota,double minutes) {
            Map<String,BigDecimal> result=new LinkedHashMap<>();
            result.put("排班容量", round(15*(quota+minutes)));
            result.put("服务质量", round(20*(points+20.0)/(5*(rated+5))));
            result.put("负荷均衡", round(20*(1-Math.min(1,load/(double)Math.max(1,capacity)))));
            result.put("服务准时", round(15*(punctual+4.0)/(visits+5)));
            result.put("服务熟悉", round(Math.min(10,2.0*familiar)));
            result.put("近期接单", round(5*(accepted+4.0)/(decisions+5)));
            return result;
        }
        private static BigDecimal round(double value) {
            return BigDecimal.valueOf(value).setScale(2,RoundingMode.HALF_UP);
        }
    }

    // Group each source independently to avoid multiplying visits by schedule rows.
    public Map<Long,Stats> forOrder(ServiceOrder order) {
        Map<Long,Stats> result=new HashMap<>();
        jdbc.query("""
            SELECT s.id,cap.minutes,COALESCE(h.load_min,0),COALESCE(h.reserved,0),COALESCE(h.familiar,0),
                COALESCE(q.n,0),COALESCE(q.points,0),COALESCE(h.visits,0),COALESCE(h.punctual,0),
                COALESCE(h.accepts,0),COALESCE(h.decisions,0)
            FROM service_staff s JOIN sys_user u ON u.id=s.user_id AND u.deleted=0 AND u.status=1
            JOIN (SELECT staff_id,SUM(IF(shift_slot='EVENING',180,240)) minutes
                FROM staff_schedule WHERE work_date=? AND schedule_status!='OFF' AND deleted=0 GROUP BY staff_id) cap ON cap.staff_id=s.id
            LEFT JOIN (SELECT staff_id,COUNT(*) n,SUM(overall_score) points FROM service_evaluation
                WHERE deleted=0 AND create_time>=NOW()-INTERVAL 90 DAY GROUP BY staff_id) q ON q.staff_id=s.id
            LEFT JOIN (
              SELECT staff_id,SUM(IF(on_day,duration,0)) load_min,
                SUM(IF(on_day AND appointment_slot=?,CASE
                    WHEN appointment_date<>CURDATE() OR order_status IN ('DISPATCHED','ACCEPTED') THEN duration
                    WHEN order_status='IN_SERVICE' THEN IF(elapsed>=duration,240,duration-elapsed)
                    ELSE 0 END,0)) reserved,
                SUM(done AND elder_id=? AND check_in_time>=NOW()-INTERVAL 180 DAY) familiar,
                SUM(recent) visits,
                SUM(recent AND CASE appointment_slot
                    WHEN 'MORNING' THEN TIME(check_in_time)>='08:00' AND TIME(check_in_time)<'12:00'
                    WHEN 'AFTERNOON' THEN TIME(check_in_time)>='13:30' AND TIME(check_in_time)<'17:30'
                    ELSE TIME(check_in_time)>='18:00' AND TIME(check_in_time)<'21:00' END
                    AND DATE(check_in_time)=appointment_date) punctual,
                SUM(replied AND dispatch_status='ACCEPTED') accepts,
                SUM(replied AND (dispatch_status IN ('ACCEPTED','REJECTED') OR reject_reason='派单超时未响应')) decisions
              FROM (
                SELECT d.staff_id,d.dispatch_status,d.reject_reason,o.elder_id,o.appointment_date,o.appointment_slot,o.order_status,
                  r.check_in_time,COALESCE(o.duration_snapshot,i.duration_minutes,60) duration,
                  GREATEST(0,COALESCE(TIMESTAMPDIFF(MINUTE,r.check_in_time,NOW()),0)) elapsed,
                  o.appointment_date=? AND d.dispatch_status IN ('PENDING_ACCEPT','ACCEPTED') AND o.order_status!='CANCELLED' on_day,
                  d.dispatch_status='ACCEPTED' AND o.order_status IN ('COMPLETED','EVALUATED') done,
                  d.dispatch_status='ACCEPTED' AND o.order_status IN ('COMPLETED','EVALUATED')
                    AND r.check_in_time>=NOW()-INTERVAL 90 DAY recent,
                  d.dispatched_at>=NOW()-INTERVAL 30 DAY replied
                FROM order_dispatch d JOIN service_order o ON o.id=d.order_id AND o.deleted=0
                JOIN service_item i ON i.id=o.service_item_id
                LEFT JOIN service_execution_record r ON r.order_id=o.id AND r.staff_id=d.staff_id AND r.deleted=0
                WHERE d.deleted=0 AND o.community_id=?
              ) records_by_staff GROUP BY staff_id
            ) h ON h.staff_id=s.id
            WHERE s.deleted=0 AND s.community_id=? AND s.service_status='ACTIVE'
            """, rs->{result.put(rs.getLong(1),new Stats(rs.getInt(2),rs.getInt(3),rs.getInt(4),rs.getInt(5),
                rs.getInt(6),rs.getInt(7),rs.getInt(8),rs.getInt(9),rs.getInt(10),rs.getInt(11)));},
            order.getAppointmentDate(),order.getAppointmentSlot(),order.getElderId(),order.getAppointmentDate(),
            order.getCommunityId(),order.getCommunityId());
        return result;
    }
}
