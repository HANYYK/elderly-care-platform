package com.yilin.elderlycare.module.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SchedulerOnly;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.order.dto.RecommendStaffVO;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.serviceitem.entity.ServiceItem;
import com.yilin.elderlycare.module.serviceitem.mapper.ServiceItemMapper;
import com.yilin.elderlycare.module.staff.entity.ServiceSkill;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.entity.StaffSchedule;
import com.yilin.elderlycare.module.staff.entity.StaffSkillRel;
import com.yilin.elderlycare.module.staff.mapper.ServiceSkillMapper;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.module.staff.mapper.StaffScheduleMapper;
import com.yilin.elderlycare.module.staff.mapper.StaffSkillRelMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * 智能推荐派单算法服务（100 分制可解释多维加权评分，采用 LambdaQueryWrapper 分步查询）
 * 先筛选资格和班次，再用容量、质量、负荷、准时率、熟悉度及接单率排序。
 */
@Service
@RequiredArgsConstructor
public class StaffRecommendService {

    private final StaffMetrics metrics;
    private static final List<String> LEVELS = List.of("JUNIOR","STANDARD","SENIOR","EXPERT");

    /**
     * 将技能等级规范化为有序索引；空值或非法值兜底至指定默认等级，避免 List.of().contains(null) 抛出空指针
     */
    public static int resolveLevelIndex(String level, String defaultLevel) {
        if (StringUtils.hasText(level)) {
            int idx = LEVELS.indexOf(level.trim().toUpperCase(java.util.Locale.ROOT));
            if (idx >= 0) {
                return idx;
            }
        }
        int fallbackIdx = LEVELS.indexOf(defaultLevel);
        return Math.max(fallbackIdx, 0);
    }

    private final ServiceOrderMapper serviceOrderMapper;
    private final ServiceItemMapper serviceItemMapper;
    private final ServiceStaffMapper serviceStaffMapper;
    private final ServiceSkillMapper serviceSkillMapper;
    private final StaffSkillRelMapper staffSkillRelMapper;
    private final StaffScheduleMapper staffScheduleMapper;
    private final CommunityInfoMapper communityInfoMapper;

    @SchedulerOnly
    public List<RecommendStaffVO> recommendTopStaff(Long orderId, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }
        checkCommunityScope(order, loginUser);

        if (!OrderStatus.PENDING_DISPATCH.name().equals(order.getOrderStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "仅待派单状态支持推荐候选人员");
        }

        List<RecommendStaffVO> allCandidates = computeCandidates(order);
        return allCandidates.size() > 3 ? allCandidates.subList(0, 3) : allCandidates;
    }

    public BigDecimal findScoreForStaff(ServiceOrder order, Long staffId) {
        if (order == null || staffId == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        // 直接复用候选人综合评分算法，保证推荐列表展示分与派单落库分完全一致
        for (RecommendStaffVO candidate : computeCandidates(order)) {
            if (Objects.equals(candidate.getStaffId(), staffId) && candidate.getRecommendScore() != null) {
                return candidate.getRecommendScore().setScale(2, RoundingMode.HALF_UP);
            }
        }
        return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }

    public List<RecommendStaffVO> computeCandidates(ServiceOrder order) {
        ServiceItem item = serviceItemMapper.selectById(order.getServiceItemId());
        if (item == null) {
            return Collections.emptyList();
        }

        // 1. 分步查询同社区在岗服务人员
        List<ServiceStaff> communityStaff = serviceStaffMapper.selectList(
                new LambdaQueryWrapper<ServiceStaff>()
                        .eq(ServiceStaff::getCommunityId, order.getCommunityId())
                        .eq(ServiceStaff::getServiceStatus, "ACTIVE")
                        .orderByAsc(ServiceStaff::getId)
                        );
        if (communityStaff.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> staffIds = communityStaff.stream().map(ServiceStaff::getId).toList();

        // 2. 技能过滤和等级过滤
        ServiceSkill requiredSkill = null;
        if (StringUtils.hasText(item.getRequiredSkillCode())) {
            requiredSkill = serviceSkillMapper.selectOne(
                    new LambdaQueryWrapper<ServiceSkill>()
                            .eq(ServiceSkill::getSkillCode, item.getRequiredSkillCode().trim())
                            .eq(ServiceSkill::getStatus, 1)
                            .last("LIMIT 1"));
            if (requiredSkill == null) {
                return Collections.emptyList();
            }
        }

        int requiredLevelIndex = resolveLevelIndex(item.getMinimumLevel(), "JUNIOR");
        Map<Long, Set<Long>> staffSkillIdMap = staffSkillRelMapper.selectList(
                        new LambdaQueryWrapper<StaffSkillRel>().in(StaffSkillRel::getStaffId, staffIds))
                .stream()
                .filter(rel -> resolveLevelIndex(rel.getCertLevel(), "STANDARD") >= requiredLevelIndex)
                .collect(Collectors.groupingBy(
                        StaffSkillRel::getStaffId,
                        Collectors.mapping(StaffSkillRel::getSkillId, Collectors.toSet())));

        Long requiredSkillId = requiredSkill != null ? requiredSkill.getId() : null;
        List<ServiceStaff> skillMatchedStaff = communityStaff.stream()
                .filter(s -> requiredSkillId == null
                        || staffSkillIdMap.getOrDefault(s.getId(), Collections.emptySet()).contains(requiredSkillId))
                .toList();
        if (skillMatchedStaff.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> matchedIds = skillMatchedStaff.stream().map(ServiceStaff::getId).toList();

        // 3. 排班空闲过滤（25 分，该时段无 AVAILABLE 且未满排班则排除）
        Map<Long, StaffSchedule> availableSlotMap = staffScheduleMapper.selectList(
                        new LambdaQueryWrapper<StaffSchedule>()
                                .in(StaffSchedule::getStaffId, matchedIds)
                                .eq(StaffSchedule::getWorkDate, order.getAppointmentDate())
                                .eq(StaffSchedule::getShiftSlot, order.getAppointmentSlot())
                                .eq(StaffSchedule::getScheduleStatus, "AVAILABLE")
                                .apply("booked_orders < max_orders"))
                .stream()
                .collect(Collectors.toMap(StaffSchedule::getStaffId, s -> s, (a, b) -> a));

        List<ServiceStaff> eligibleStaff = skillMatchedStaff.stream()
                .filter(s -> availableSlotMap.containsKey(s.getId()))
                .toList();
        if (eligibleStaff.isEmpty()) {
            return Collections.emptyList();
        }

        // 4. 统计候选人当日总在岗占单负荷（用于 5/3/1 档负荷均衡加分）
        List<Long> eligibleIds = eligibleStaff.stream().map(ServiceStaff::getId).toList();
        Map<Long, Integer> todayBookedMap = new HashMap<>();
        for (StaffSchedule sched : staffScheduleMapper.selectList(
                new LambdaQueryWrapper<StaffSchedule>()
                        .in(StaffSchedule::getStaffId, eligibleIds)
                        .eq(StaffSchedule::getWorkDate, order.getAppointmentDate()))) {
            todayBookedMap.merge(sched.getStaffId(),
                    sched.getBookedOrders() != null ? sched.getBookedOrders() : 0, Integer::sum);
        }

        var stats=metrics.forOrder(order);
        int available=BookingRules.available(order.getAppointmentDate(),order.getAppointmentSlot(),java.time.LocalDateTime.now());
        int duration=order.getDurationSnapshot()==null ? item.getDurationMinutes() : order.getDurationSnapshot();
        CommunityInfo community = communityInfoMapper.selectById(order.getCommunityId());
        String communityName = community != null ? community.getCommunityName() : ("社区#" + order.getCommunityId());
        List<RecommendStaffVO> candidates = new ArrayList<>(eligibleStaff.size());
        for (ServiceStaff staff : eligibleStaff) {
            StaffSchedule slotSched = availableSlotMap.get(staff.getId());
            int remainingQuota = slotSched.getMaxOrders() - slotSched.getBookedOrders();
            int todayCount = todayBookedMap.getOrDefault(staff.getId(), 0);

            var stat=stats.get(staff.getId());
            if(stat==null) continue;
            int minutes=available-stat.reserved();
            if(minutes<duration) continue;
            BigDecimal avgRating=staff.getAvgRating()==null?BigDecimal.ZERO:staff.getAvgRating();
            var parts=stat.scores((double)remainingQuota/slotSched.getMaxOrders(),
                    (double)minutes/BookingRules.length(order.getAppointmentSlot()));
            BigDecimal totalScore=parts.values().stream().reduce(BigDecimal.ZERO,BigDecimal::add);
            List<String> reasons = new ArrayList<>();
            parts.forEach((key,value)->reasons.add(key+"（+"+value+"分）"));
            RecommendStaffVO vo = new RecommendStaffVO();
            vo.setScoreBreakdown(parts);
            vo.setRemainingMinutes(minutes);
            vo.setFamiliarServiceCount(stat.familiar());
            vo.setStaffId(staff.getId());
            vo.setStaffCode(staff.getStaffCode());
            vo.setStaffName(staff.getStaffName());
            vo.setJobTitle(staff.getJobTitle());
            vo.setCommunityId(staff.getCommunityId());
            vo.setCommunityName(communityName);
            vo.setAvgRating(avgRating.setScale(2, RoundingMode.HALF_UP));
            vo.setScheduleId(slotSched.getId());
            vo.setRemainingQuota(remainingQuota);
            vo.setTodayOrderCount(todayCount);
            vo.setRecommendScore(totalScore);
            vo.setMatchReasons(reasons);
            candidates.add(vo);
        }

        candidates.sort(Comparator
                .comparing(RecommendStaffVO::getRecommendScore).reversed()
                .thenComparing(RecommendStaffVO::getFamiliarServiceCount, Comparator.reverseOrder())
                .thenComparing(x->x.getScoreBreakdown().get("服务质量"),Comparator.reverseOrder())
                .thenComparing(RecommendStaffVO::getRemainingMinutes, Comparator.reverseOrder())
                .thenComparing(RecommendStaffVO::getStaffId));

        return candidates;
    }

    private void checkCommunityScope(ServiceOrder order, LoginUser loginUser) {
        if (SecurityScopeUtils.isAreaAdmin(loginUser)) {
            SecurityScopeUtils.assertCommunityAllowed(loginUser, order.getCommunityId());
            return;
        }
        Long commId = loginUser != null ? loginUser.getCommunityId() : null;
        if (commId == null || !Objects.equals(order.getCommunityId(), commId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问其他社区订单的派单推荐");
        }
    }
}
