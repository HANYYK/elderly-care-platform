package com.yilin.elderlycare.module.emergency.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SchedulerOnly;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.mapper.ElderProfileMapper;
import com.yilin.elderlycare.module.elder.service.FamilyRelationService;
import com.yilin.elderlycare.module.emergency.dto.EmergencyEventVO;
import com.yilin.elderlycare.module.emergency.dto.EmergencyQueryRequest;
import com.yilin.elderlycare.module.emergency.dto.EmergencyReportRequest;
import com.yilin.elderlycare.module.emergency.dto.EmergencyResolveRequest;
import com.yilin.elderlycare.module.emergency.entity.EmergencyEvent;
import com.yilin.elderlycare.module.emergency.mapper.EmergencyEventMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.module.system.service.SysNotificationService;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import com.yilin.elderlycare.module.system.service.PrivacyService;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 紧急事件上报、社区受理与结案业务服务（审计要求严禁物理或逻辑删除记录）
 */
@Service
@RequiredArgsConstructor
public class EmergencyEventService {

    public static final String STATUS_REPORTED = "REPORTED";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_RESOLVED = "RESOLVED";
    public static final String STATUS_FALSE_ALARM = "FALSE_ALARM";

    public static final String SEVERITY_LOW = "LOW";
    public static final String SEVERITY_MEDIUM = "MEDIUM";
    public static final String SEVERITY_HIGH = "HIGH";

    private static final DateTimeFormatter EVENT_NO_TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private static final Map<String, String> EVENT_TYPE_LABELS = Map.of(
            "FALL", "跌倒求助",
            "DISCOMFORT", "身体不适",
            "DEVICE_ALERT", "居家设备告警",
            "OTHER", "其他紧急求助"
    );

    private static final Map<String, String> SEVERITY_LABELS = Map.of(
            SEVERITY_HIGH, "高危紧急",
            SEVERITY_MEDIUM, "中度紧急",
            SEVERITY_LOW, "一般求助"
    );

    private static final Set<String> VALID_SEVERITY_LEVELS = Set.of(SEVERITY_LOW, SEVERITY_MEDIUM, SEVERITY_HIGH);
    private static final Set<String> VALID_EVENT_STATUSES = Set.of(
            STATUS_REPORTED, STATUS_PROCESSING, STATUS_RESOLVED, STATUS_FALSE_ALARM
    );
    private static final Set<String> VALID_RESOLVE_STATUSES = Set.of(STATUS_RESOLVED, STATUS_FALSE_ALARM);

    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final org.springframework.transaction.support.TransactionTemplate transactions;
    @org.springframework.beans.factory.annotation.Value("${app.emergency.high-minutes:1}") private int high;
    @org.springframework.beans.factory.annotation.Value("${app.emergency.medium-minutes:3}") private int medium;
    @org.springframework.beans.factory.annotation.Value("${app.emergency.low-minutes:10}") private int low;
    @org.springframework.beans.factory.annotation.Value("${app.schedule.enabled:true}") private boolean enabled;

    private final EmergencyEventMapper emergencyEventMapper;
    private final PrivacyService privacy;
    private final FamilyRelationService familyRelationService;
    private final SysNotificationService sysNotificationService;
    private final ElderProfileMapper elderProfileMapper;
    private final SysUserMapper sysUserMapper;
    private final CommunityInfoMapper communityInfoMapper;

    /**
     * 上报紧急求助事件并向所属社区全部 DISPATCHER 写入站内预警通知
     */
    @Transactional(rollbackFor = Exception.class)
    public EmergencyEventVO reportEmergency(EmergencyReportRequest request, LoginUser loginUser) {
        if (!hasRole(loginUser, RoleCode.ELDER) && !hasRole(loginUser, RoleCode.FAMILY)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "仅老年用户或家属用户可上报紧急求助事件");
        }
        // 复用公共归属校验：ELDER 仅本人、FAMILY 仅已审核绑定老人
        ElderProfile elder = familyRelationService.assertCanOperateElder(request.getElderId(), loginUser);

        String digest = null;
        if(request.getRequestId()!=null) {
            digest=com.yilin.elderlycare.module.order.service.RequestDigest.of(request);
            jdbc.queryForObject("SELECT id FROM sys_user WHERE id=? FOR UPDATE",Long.class,loginUser.getUserId());
            var prior=emergencyEventMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<EmergencyEvent>()
                .eq(EmergencyEvent::getReporterUserId,loginUser.getUserId()).eq(EmergencyEvent::getRequestId,request.getRequestId()).last("FOR UPDATE"));
            if(prior!=null) {
                if(!digest.equals(prior.getRequestHash())) throw new BusinessException(ResultCode.CONFLICT,"求助内容已变化，请重新提交");
                return assembleVOList(List.of(prior)).get(0);
            }
        }
        String eventType = request.getEventType().trim();
        String eventTypeLabel = EVENT_TYPE_LABELS.get(eventType);
        if (eventTypeLabel == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "不支持的紧急事件类型");
        }

        String severityLevel = StringUtils.hasText(request.getSeverityLevel())
                ? request.getSeverityLevel().trim()
                : SEVERITY_HIGH;
        if (!VALID_SEVERITY_LEVELS.contains(severityLevel)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "不支持的紧急严重程度级别");
        }

        String locationText = request.getLocationText().trim();
        String description = request.getDescription().trim();

        EmergencyEvent entity = new EmergencyEvent();
        entity.setCommunityId(elder.getCommunityId());
        entity.setElderId(elder.getId());
        entity.setReporterUserId(loginUser.getUserId());
        entity.setEventType(eventType);
        entity.setSeverityLevel(severityLevel);
        entity.setLocationText(locationText);
        entity.setDescription(description);
        entity.setEventStatus(STATUS_REPORTED);
        entity.setRequestId(request.getRequestId());
        entity.setRequestHash(digest);
        entity.setResponseDueAt(LocalDateTime.now().plusMinutes(switch(severityLevel) {
            case "HIGH" -> high; case "MEDIUM" -> medium; default -> low;
        }));

        // 生成 EM + yyyyMMddHHmmss + 3位随机编号，极小概率并发冲突时重试
        boolean inserted = false;
        for (int attempt = 0; attempt < 3; attempt++) {
            entity.setEventNo(generateEventNo());
            try {
                emergencyEventMapper.insert(entity);
                inserted = true;
                break;
            } catch (DuplicateKeyException ignored) {
                // 编号极低概率碰撞，重新生成再试
            }
        }
        if (!inserted) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "生成事件编号失败，请重试");
        }

        // 直接批量写入社区全部在岗 DISPATCHER 的站内紧急通知（全中文，不暴露英文枚举）
        String severityLabel = SEVERITY_LABELS.getOrDefault(severityLevel, "一般求助");
        String notifyTitle = "紧急事件待受理：" + eventTypeLabel;
        String notifyContent = "事件 " + entity.getEventNo() + "（" + severityLabel + "），请立即查看并受理。";
        int count = emergencyEventMapper.insertEmergencyNotificationsForCommunityStaff(
                elder.getCommunityId(), notifyTitle, notifyContent, entity.getId());
        entity.setCommunityNotified(count);
        if(count==0) {
            entity.setEscalatedAt(LocalDateTime.now());
            entity.setAreaNotified(notifyArea(entity,"社区暂无可通知人员"));
        }
        emergencyEventMapper.updateById(entity);
        var family=sysNotificationService.resolveElderResidentReceivers(entity.getElderId(),null);
        family.remove(loginUser.getUserId());
        sysNotificationService.sendNotifications(family,"EMERGENCY","家人发起紧急求助",
            "求助已登记，事件编号 "+entity.getEventNo()+"，请关注处理进度。", entity.getId());

        EmergencyEvent saved = emergencyEventMapper.selectById(entity.getId());
        return assembleVOList(List.of(saved != null ? saved : entity)).get(0);
    }

    /**
     * 管理端分页查询紧急事件（DISPATCHER 仅本社区、AREA_ADMIN 仅绑定社区集合；未结案按严重程度降序+上报时间升序）
     */
    public PageResult<EmergencyEventVO> pageEmergencies(EmergencyQueryRequest query, LoginUser loginUser) {
        long safePageNum = Math.max(1L, query.getPageNum());
        long safePageSize = Math.min(100L, Math.max(1L, query.getPageSize()));

        boolean isAreaAdmin = hasRole(loginUser, RoleCode.AREA_ADMIN);
        boolean isDispatcher = hasRole(loginUser, RoleCode.DISPATCHER);
        if (!isAreaAdmin && !isDispatcher) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看应急事件列表");
        }

        List<Long> communityScope;
        if (isAreaAdmin) {
            if (query.getCommunityId() != null) {
                SecurityScopeUtils.assertCommunityAllowed(loginUser, query.getCommunityId());
                communityScope = List.of(query.getCommunityId());
            } else {
                communityScope = SecurityScopeUtils.visibleCommunityIds(loginUser);
            }
        } else {
            communityScope = List.of(requireStaffCommunityId(loginUser));
        }

        String statusFilter = null;
        if (StringUtils.hasText(query.getEventStatus())) {
            statusFilter = query.getEventStatus().trim();
            if (!VALID_EVENT_STATUSES.contains(statusFilter)) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "不支持的事件状态筛选值");
            }
        }

        String severityFilter = null;
        if (StringUtils.hasText(query.getSeverityLevel())) {
            severityFilter = query.getSeverityLevel().trim();
            if (!VALID_SEVERITY_LEVELS.contains(severityFilter)) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "不支持的严重程度筛选值");
            }
        }

        if (query.getDateFrom() != null && query.getDateTo() != null && query.getDateFrom().isAfter(query.getDateTo())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "开始日期不能晚于结束日期");
        }

        if (communityScope.isEmpty()) {
            return new PageResult<>(0, safePageNum, safePageSize, Collections.emptyList());
        }

        LocalDateTime startTime = query.getDateFrom() != null ? query.getDateFrom().atStartOfDay() : null;
        LocalDateTime endTimeExclusive = query.getDateTo() != null ? query.getDateTo().plusDays(1).atStartOfDay() : null;

        IPage<EmergencyEvent> page = emergencyEventMapper.selectEmergencyPage(
                new Page<>(safePageNum, safePageSize),
                communityScope,
                statusFilter,
                severityFilter,
                startTime,
                endTimeExclusive);

        List<EmergencyEventVO> records = assembleVOList(page.getRecords());
        records.forEach(this::maskSummary);
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), records);
    }

    private void maskSummary(EmergencyEventVO row) {
        row.setElderName(PrivacyService.name(row.getElderName()));
        row.setReporterName(PrivacyService.name(row.getReporterName()));
        row.setElderPhone(PrivacyService.phone(row.getElderPhone()));
        row.setReporterPhone(PrivacyService.phone(row.getReporterPhone()));
        row.setLocationText(row.getCommunityName());
        row.setDescription("请进入详情查看");
        row.setHandleResult(null);
    }

    private EmergencyEventVO managedDetail(EmergencyEvent event, LoginUser actor) {
        var row = assembleVOList(List.of(event)).get(0);
        privacy.access(actor,event.getCommunityId(),"VIEW_EMERGENCY",event.getId());
        if (!Set.of("REPORTED","PROCESSING").contains(event.getEventStatus())) {
            row.setElderPhone(null);
            row.setReporterPhone(null);
            row.setLocationText(row.getCommunityName());
        }
        return row;
    }

    /**
     * 查询单条紧急事件详情（DISPATCHER 仅本社区、ADMIN 全部）
     */
    public EmergencyEventVO getDetail(Long id, LoginUser loginUser) {
        EmergencyEvent event = requireExistingEvent(id);
        checkManageCommunityScope(event.getCommunityId(), loginUser);
        return managedDetail(event,loginUser);
    }

    /**
     * 社区受理紧急事件：REPORTED -> PROCESSING（原子条件更新防并发覆写）
     */
    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public EmergencyEventVO handleEmergency(Long id, LoginUser loginUser) {
        EmergencyEvent event = requireExistingEvent(id);
        checkManageCommunityScope(event.getCommunityId(), loginUser);

        if (!STATUS_REPORTED.equals(event.getEventStatus())) {
            throw new BusinessException(ResultCode.CONFLICT,
                    "当前事件状态为 " + event.getEventStatus() + "，仅待受理状态支持受理");
        }

        LocalDateTime now = LocalDateTime.now();
        int updated = emergencyEventMapper.handleEmergencyAtomically(id, loginUser.getUserId(), now);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该紧急事件已被其他调度员受理，请刷新");
        }

        EmergencyEvent fresh = emergencyEventMapper.selectById(id);
        EmergencyEvent target = fresh != null ? fresh : event;
        String eventTypeLabel = EVENT_TYPE_LABELS.getOrDefault(target.getEventType(), "紧急求助");
        sysNotificationService.sendNotifications(
                sysNotificationService.resolveElderResidentReceivers(target.getElderId(), target.getReporterUserId()),
                "EMERGENCY",
                "紧急求助已由社区受理",
                String.format("您上报的%s（编号 %s）已由社区调度员受理跟进，工作人员正尽快核查处置。",
                        eventTypeLabel, target.getEventNo()),
                target.getId());
        return managedDetail(target,loginUser);
    }

    /**
     * 社区结案紧急事件：仅 PROCESSING -> RESOLVED / FALSE_ALARM，处置结果不少于10字
     */
    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public EmergencyEventVO resolveEmergency(Long id, EmergencyResolveRequest request, LoginUser loginUser) {
        EmergencyEvent event = requireExistingEvent(id);
        checkManageCommunityScope(event.getCommunityId(), loginUser);

        if (!STATUS_PROCESSING.equals(event.getEventStatus())) {
            throw new BusinessException(ResultCode.CONFLICT,
                    "当前事件状态为 " + event.getEventStatus() + "，仅处置中的事件支持结案操作");
        }

        String resultStatus = request.getResultStatus().trim();
        if (!VALID_RESOLVE_STATUSES.contains(resultStatus)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "结案状态仅支持 RESOLVED 或 FALSE_ALARM");
        }

        String handleResult = request.getHandleResult() != null ? request.getHandleResult().trim() : "";
        if (handleResult.length() < 10) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "处置结果说明不能为空且不少于10个字符");
        }

        LocalDateTime now = LocalDateTime.now();
        int updated = emergencyEventMapper.resolveEmergencyAtomically(id, resultStatus, handleResult, now);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该紧急事件状态已变更或已结案，请刷新");
        }

        EmergencyEvent fresh = emergencyEventMapper.selectById(id);
        EmergencyEvent target = fresh != null ? fresh : event;
        String eventTypeLabel = EVENT_TYPE_LABELS.getOrDefault(target.getEventType(), "紧急求助");
        String resultLabel = STATUS_FALSE_ALARM.equals(resultStatus) ? "核查为误报" : "已处置结案";
        sysNotificationService.sendNotifications(
                sysNotificationService.resolveElderResidentReceivers(target.getElderId(), target.getReporterUserId()),
                "EMERGENCY",
                "紧急求助已结案（" + resultLabel + "）",
                String.format("您上报的%s（编号 %s）已完成社区处置（%s）：%s",
                        eventTypeLabel, target.getEventNo(), resultLabel, handleResult),
                target.getId());
        return managedDetail(target,loginUser);
    }

    private EmergencyEvent requireExistingEvent(Long id) {
        EmergencyEvent event = emergencyEventMapper.selectById(id);
        if (event == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "紧急事件记录不存在");
        }
        return event;
    }

    private int notifyArea(EmergencyEvent event, String title) {
        return jdbc.update("""
            INSERT INTO sys_notification(receiver_user_id,notify_type,title,content,biz_id,is_read,deleted)
            SELECT DISTINCT u.id,'EMERGENCY',?,?,?,0,0
            FROM sys_user u JOIN sys_user_community c ON c.user_id=u.id AND c.deleted=0
            JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id
            WHERE c.community_id=? AND u.status=1 AND u.deleted=0 AND r.role_code='AREA_ADMIN'
              AND r.status=1 AND r.deleted=0
            """,title,"请跟进紧急事件 "+event.getEventNo(),event.getId(),event.getCommunityId());
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=15000)
    public void scanDue() {
        if (!enabled) return;
        for (Long id: jdbc.queryForList("""
            SELECT id FROM emergency_event WHERE deleted=0 AND event_status='REPORTED'
            AND reminded_at IS NULL AND response_due_at<=NOW() ORDER BY response_due_at LIMIT 100
            """,Long.class)) {
            transactions.executeWithoutResult(status -> remind(id));
        }
    }

    @Transactional
    public void remind(Long id) {
        if(jdbc.update("""
            UPDATE emergency_event SET reminded_at=NOW(),escalated_at=COALESCE(escalated_at,NOW())
            WHERE id=? AND deleted=0 AND event_status='REPORTED' AND reminded_at IS NULL AND response_due_at<=NOW()
            """,id)==0) return;
        var event=emergencyEventMapper.selectById(id);
        int area=notifyArea(event,"紧急求助超时未受理");
        int local=emergencyEventMapper.insertEmergencyNotificationsForCommunityStaff(event.getCommunityId(),
            "紧急求助超时未受理","请立即查看事件 "+event.getEventNo(),id);
        jdbc.update("UPDATE emergency_event SET area_notified=?,community_notified=? WHERE id=?",area,local,id);
        sysNotificationService.sendNotifications(sysNotificationService.resolveElderResidentReceivers(event.getElderId(),null),
            "EMERGENCY","求助尚未受理","事件 "+event.getEventNo()+" 仍待受理，请主动联系社区。",id);
    }

    public List<EmergencyEventVO> mine(Long elderId,LoginUser user) {
        familyRelationService.assertCanOperateElder(elderId,user);
        var rows=emergencyEventMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<EmergencyEvent>()
            .eq(EmergencyEvent::getElderId,elderId).orderByDesc(EmergencyEvent::getId).last("LIMIT 30"));
        var result=assembleVOList(rows);
        result.forEach(x->{ x.setReporterPhone(null); x.setElderPhone(null); });
        return result;
    }

    private void checkManageCommunityScope(Long targetCommunityId, LoginUser loginUser) {
        if (!hasRole(loginUser, RoleCode.AREA_ADMIN) && !hasRole(loginUser, RoleCode.DISPATCHER)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权操作应急事件记录");
        }
        SecurityScopeUtils.assertCommunityAllowed(loginUser, targetCommunityId);
    }

    private Long requireStaffCommunityId(LoginUser loginUser) {
        return SecurityScopeUtils.requireDispatcherCommunityId(loginUser);
    }

    private String generateEventNo() {
        int rand = ThreadLocalRandom.current().nextInt(1000);
        return "EM" + EVENT_NO_TIME_FMT.format(LocalDateTime.now()) + String.format("%03d", rand);
    }

    private List<EmergencyEventVO> assembleVOList(List<EmergencyEvent> events) {
        if (events == null || events.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Long> elderIds = events.stream().map(EmergencyEvent::getElderId).collect(Collectors.toSet());
        Map<Long, ElderProfile> elderMap = elderProfileMapper.selectBatchIds(elderIds).stream()
                .collect(Collectors.toMap(ElderProfile::getId, Function.identity(), (a, b) -> a));

        Set<Long> userIds = new HashSet<>();
        for (EmergencyEvent e : events) {
            if (e.getReporterUserId() != null) {
                userIds.add(e.getReporterUserId());
            }
            if (e.getHandlerUserId() != null) {
                userIds.add(e.getHandlerUserId());
            }
        }
        Map<Long, SysUser> userMap = userIds.isEmpty()
                ? Collections.emptyMap()
                : sysUserMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));

        Map<Long, String> communityMap = communityInfoMapper.selectList(null).stream()
                .collect(Collectors.toMap(CommunityInfo::getId, CommunityInfo::getCommunityName, (a, b) -> a));

        return events.stream().map(e -> {
            ElderProfile elder = elderMap.get(e.getElderId());
            SysUser reporter = userMap.get(e.getReporterUserId());
            SysUser handler = e.getHandlerUserId() != null ? userMap.get(e.getHandlerUserId()) : null;

            return EmergencyEventVO.builder()
                    .id(e.getId())
                    .eventNo(e.getEventNo())
                    .communityId(e.getCommunityId())
                    .communityName(communityMap.getOrDefault(e.getCommunityId(), "未知社区"))
                    .elderId(e.getElderId())
                    .elderCode(elder != null ? elder.getElderCode() : "")
                    .elderName(elder != null ? elder.getName() : "未知老人")
                    .elderPhone(elder != null ? elder.getPhone() : null)
                    .reporterUserId(e.getReporterUserId())
                    .reporterName(reporter != null ? reporter.getRealName() : "未知上报人")
                    .reporterPhone(reporter != null ? reporter.getPhone() : null)
                    .eventType(e.getEventType())
                    .eventTypeLabel(EVENT_TYPE_LABELS.getOrDefault(e.getEventType(), e.getEventType()))
                    .communityNotified(e.getCommunityNotified()).areaNotified(e.getAreaNotified())
                    .responseDueAt(e.getResponseDueAt()).remindedAt(e.getRemindedAt()).escalatedAt(e.getEscalatedAt())
                    .severityLevel(e.getSeverityLevel())
                    .locationText(e.getLocationText())
                    .description(e.getDescription())
                    .eventStatus(e.getEventStatus())
                    .handlerUserId(e.getHandlerUserId())
                    .handlerName(handler != null ? handler.getRealName() : null)
                    .handledAt(e.getHandledAt())
                    .handleResult(e.getHandleResult())
                    .resolvedAt(e.getResolvedAt())
                    .createTime(e.getCreateTime())
                    .updateTime(e.getUpdateTime())
                    .build();
        }).toList();
    }

    private boolean hasRole(LoginUser loginUser, String roleCode) {
        return SecurityScopeUtils.hasRole(loginUser, roleCode);
    }
}
