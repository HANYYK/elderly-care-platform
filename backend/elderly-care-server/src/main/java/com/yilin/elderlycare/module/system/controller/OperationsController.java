package com.yilin.elderlycare.module.system.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.*;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.order.dto.RecommendStaffVO;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.order.service.StaffRecommendService;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
@PreAuthorize("hasAuthority('dashboard:view')")
public class OperationsController {
    private final JdbcTemplate db;
    private final ServiceOrderMapper orders;
    private final StaffRecommendService recommendations;

    private List<Long> scope(LoginUser user, Long requested) {
        if (SecurityScopeUtils.isWorker(user) ||
                !(SecurityScopeUtils.isDispatcher(user) || SecurityScopeUtils.isAreaAdmin(user)))
            throw new BusinessException(ResultCode.FORBIDDEN,"仅供管理端使用");
        var ids=SecurityScopeUtils.visibleCommunityIds(user);
        if(requested==null) return ids;
        if(!ids.contains(requested)) throw new BusinessException(ResultCode.FORBIDDEN,"不在管理范围内");
        return List.of(requested);
    }

    @GetMapping("/dashboard/workbench")
    public Result<List<Map<String,Object>>> workbench(@AuthenticationPrincipal LoginUser user,
                                                       @RequestParam(required=false) Long communityId) {
        List<Map<String,Object>> result=new ArrayList<>();
        for(long id:scope(user,communityId)) {
            var row=db.queryForMap("""
                SELECT c.id communityId, c.community_name communityName,
                  COUNT(CASE WHEN o.appointment_date=CURDATE() AND o.order_status NOT IN ('CANCELLED','REVIEW_REJECTED') THEN 1 END) today,
                  COUNT(CASE WHEN o.appointment_date=CURDATE() AND o.order_status IN ('COMPLETED','EVALUATED') THEN 1 END) finished,
                  COUNT(CASE WHEN o.order_status='PENDING_DISPATCH' THEN 1 END) pending,
                  (SELECT COUNT(*) FROM emergency_event x WHERE x.deleted=0 AND x.event_status='REPORTED' AND x.community_id=c.id) urgent,
                  (SELECT COUNT(*) FROM emergency_event x WHERE x.deleted=0 AND x.event_status='REPORTED' AND x.community_id=c.id AND x.response_due_at<=NOW()) overdue
                FROM community_info c LEFT JOIN service_order o ON o.community_id=c.id AND o.deleted=0
                WHERE c.id=? GROUP BY c.id,c.community_name
                """,id);
            row.put("followUps", db.queryForList("""
                SELECT f.id,f.state,o.order_no orderNo,e.overall_score score,
                (SELECT COUNT(*) FROM service_follow_up_record r WHERE r.follow_id=f.id) attempts
                FROM service_follow_up f JOIN service_evaluation e ON e.id=f.evaluation_id
                JOIN service_order o ON o.id=e.order_id
                WHERE f.state!='CLOSED' AND o.community_id=? AND o.deleted=0 AND e.deleted=0 ORDER BY f.created_at
                """,id));
            result.add(row);
        }
        result.sort(Comparator.comparingLong(x->-((Number)x.get("overdue")).longValue()));
        return Result.success(result);
    }

    @GetMapping("/privacy/audit")
    @PreAuthorize("hasAuthority('privacy:audit:view')")
    public Result<List<Map<String,Object>>> audit(@AuthenticationPrincipal LoginUser user,
                                                   @RequestParam Long communityId) {
        scope(user,communityId);
        String sql="SELECT actor_id actorId, action_code actionCode, object_id objectId, purpose, row_count_exported rowCount, created_at createdAt FROM sys_sensitive_access_log WHERE community_id=? ";
        if(!SecurityScopeUtils.isAreaAdmin(user)) sql+="AND actor_id="+user.getUserId();
        return Result.success(db.queryForList(sql+" ORDER BY id DESC LIMIT 100",communityId));
    }

    public record Feedback(String note,boolean close) {}
    @PostMapping("/follow-ups/{id}/records")
    @PreAuthorize("hasAuthority('dashboard:view') and hasAuthority('order:view')")
    @Transactional
    public Result<Boolean> record(@AuthenticationPrincipal LoginUser user,@PathVariable Long id,@RequestBody Feedback body) {
        if(body.note()==null || body.note().isBlank() || body.note().length()>500)
            throw new BusinessException(ResultCode.BAD_REQUEST,"请填写500字以内的处理结果");
        var ids=db.queryForList("""
            SELECT o.community_id FROM service_follow_up f JOIN service_evaluation e ON e.id=f.evaluation_id
            JOIN service_order o ON o.id=e.order_id WHERE f.id=? AND e.deleted=0 AND o.deleted=0 FOR UPDATE
            """,Long.class,id);
        if(ids.isEmpty()) throw new BusinessException(ResultCode.NOT_FOUND,"回访任务不存在");
        scope(user,ids.get(0));
        if(db.update("UPDATE service_follow_up SET state=?,closed_at=IF(?,NOW(),NULL) WHERE id=? AND state!='CLOSED'",
                body.close()?"CLOSED":"OPEN",body.close(),id)==0)
            throw new BusinessException(ResultCode.CONFLICT,"回访已关闭");
        db.update("INSERT INTO service_follow_up_record(follow_id,actor_id,note) VALUES(?,?,?)",id,user.getUserId(),body.note().trim());
        return Result.success(true);
    }

    record Demand(ServiceOrder order,List<RecommendStaffVO> people) {}
    public record Gap(Long communityId,LocalDate date,String shiftSlot,String orderNo,Long orderId,int minutes,String reason) {}
    @GetMapping("/dashboard/resource-gap")
    @Transactional(readOnly=true)
    public Result<List<Gap>> gaps(@AuthenticationPrincipal LoginUser user,@RequestParam(required=false) Long communityId) {
        var ids=scope(user,communityId);
        List<Gap> gaps=new ArrayList<>();
        if(ids.isEmpty()) return Result.success(gaps);
        LocalDate today=LocalDate.now();
        var pending=orders.selectList(new LambdaQueryWrapper<ServiceOrder>().in(ServiceOrder::getCommunityId,ids)
            .eq(ServiceOrder::getOrderStatus,"PENDING_DISPATCH").between(ServiceOrder::getAppointmentDate,today,today.plusDays(6)));
        var demands=pending.stream().map(o->new Demand(o,recommendations.computeCandidates(o)))
            .sorted(Comparator.comparingInt((Demand x)->x.people().size())
                .thenComparingInt(x->-duration(x.order())).thenComparing(x->x.order().getId())).toList();
        Map<Long,Integer> used=new HashMap<>(), minutes=new HashMap<>();
        Map<Long,String> requirements=new HashMap<>();
        for(var demand:demands) {
            var o=demand.order();
            int cost=duration(o);
            var pick=demand.people().stream().filter(person ->
                    used.getOrDefault(person.getScheduleId(),0)<person.getRemainingQuota()
                    && minutes.getOrDefault(person.getScheduleId(),0)+cost<=person.getRemainingMinutes()).findFirst();
            if(pick.isPresent()) {
                Long shift=pick.get().getScheduleId();
                used.merge(shift,1,Integer::sum);
                minutes.merge(shift,cost,Integer::sum);
            } else gaps.add(new Gap(o.getCommunityId(),o.getAppointmentDate(),o.getAppointmentSlot(),o.getOrderNo(),o.getId(),cost,
                requirements.computeIfAbsent(o.getServiceItemId(),this::requirement)
                    +(demand.people().isEmpty()?" · 暂无符合条件的排班":" · 同班次容量不足")));
        }
        gaps.sort(Comparator.comparing(Gap::date));
        return Result.success(gaps);
    }
    private String requirement(Long itemId) {
        return db.queryForObject("""
            SELECT CONCAT(i.item_name, ' · ', COALESCE(s.skill_name,NULLIF(i.required_skill_code,''),'无指定技能'))
            FROM service_item i LEFT JOIN service_skill s ON s.skill_code=i.required_skill_code
            WHERE i.id=?
            """, String.class,itemId);
    }
    private int duration(ServiceOrder order) { return Objects.requireNonNullElse(order.getDurationSnapshot(),60); }
}
