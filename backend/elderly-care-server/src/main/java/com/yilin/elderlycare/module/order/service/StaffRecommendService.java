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
 * 规则：技能匹配(40，不匹配排除) + 同社区(20) + 排班空闲(25，无可用排班排除) + 服务质量(10) + 负荷均衡(5)
 */
@Service
@RequiredArgsConstructor
public class StaffRecommendService {

    private static final BigDecimal WEIGHT_SKILL = new BigDecimal("40.00");
    private static final BigDecimal WEIGHT_COMMUNITY = new BigDecimal("20.00");
    private static final BigDecimal WEIGHT_SCHEDULE = new BigDecimal("25.00");
    private static final BigDecimal FIVE = new BigDecimal("5.0");
    private static final BigDecimal TEN = new BigDecimal("10.0");

    private static final Map<String, String> SLOT_NAME_MAP = Map.of(
            "MORNING", "上午时段",
            "AFTERNOON", "下午时段",
            "EVENING", "晚间时段"
    );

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
        ServiceStaff staff = serviceStaffMapper.selectById(staffId);
        if (staff == null
                || !"ACTIVE".equals(staff.getServiceStatus())
                || !Objects.equals(staff.getCommunityId(), order.getCommunityId())) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        ServiceItem item = serviceItemMapper.selectById(order.getServiceItemId());
        if (item == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (StringUtils.hasText(item.getRequiredSkillCode())) {
            ServiceSkill requiredSkill = serviceSkillMapper.selectOne(
                    new LambdaQueryWrapper<ServiceSkill>()
                            .eq(ServiceSkill::getSkillCode, item.getRequiredSkillCode().trim())
                            .eq(ServiceSkill::getStatus, 1)
                            .last("LIMIT 1"));
            if (requiredSkill == null) {
                return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            }
            long relCount = staffSkillRelMapper.selectCount(
                    new LambdaQueryWrapper<StaffSkillRel>()
                            .eq(StaffSkillRel::getStaffId, staffId)
                            .eq(StaffSkillRel::getSkillId, requiredSkill.getId()));
            if (relCount <= 0) {
                return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            }
        }
        StaffSchedule slotSched = staffScheduleMapper.selectOne(
                new LambdaQueryWrapper<StaffSchedule>()
                        .eq(StaffSchedule::getStaffId, staffId)
                        .eq(StaffSchedule::getWorkDate, order.getAppointmentDate())
                        .eq(StaffSchedule::getShiftSlot, order.getAppointmentSlot())
                        .eq(StaffSchedule::getScheduleStatus, "AVAILABLE")
                        .apply("booked_orders < max_orders")
                        .last("LIMIT 1"));
        if (slotSched == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        int todayCount = 0;
        for (StaffSchedule sched : staffScheduleMapper.selectList(
                new LambdaQueryWrapper<StaffSchedule>()
                        .eq(StaffSchedule::getStaffId, staffId)
                        .eq(StaffSchedule::getWorkDate, order.getAppointmentDate()))) {
            todayCount += sched.getBookedOrders() != null ? sched.getBookedOrders() : 0;
        }
        BigDecimal avgRating = staff.getAvgRating() != null ? staff.getAvgRating() : new BigDecimal("5.00");
        BigDecimal qualityScore = avgRating.divide(FIVE, 6, RoundingMode.HALF_UP)
                .multiply(TEN)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal loadScore = todayCount == 0 ? new BigDecimal("5.00")
                : (todayCount == 1 ? new BigDecimal("3.00") : new BigDecimal("1.00"));
        return WEIGHT_SKILL
                .add(WEIGHT_COMMUNITY)
                .add(WEIGHT_SCHEDULE)
                .add(qualityScore)
                .add(loadScore)
                .setScale(2, RoundingMode.HALF_UP);
    }

    public List<RecommendStaffVO> computeCandidates(ServiceOrder order) {
        ServiceItem item = serviceItemMapper.selectById(order.getServiceItemId());
        if (item == null) {
            return Collections.emptyList();
        }

        // 1. 分步查询同社区在岗服务人员（上限 200 人）
        List<ServiceStaff> communityStaff = serviceStaffMapper.selectList(
                new LambdaQueryWrapper<ServiceStaff>()
                        .eq(ServiceStaff::getCommunityId, order.getCommunityId())
                        .eq(ServiceStaff::getServiceStatus, "ACTIVE")
                        .orderByAsc(ServiceStaff::getId)
                        .last("LIMIT 200"));
        if (communityStaff.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> staffIds = communityStaff.stream().map(ServiceStaff::getId).toList();

        // 2. 技能过滤（40 分，不匹配直接排除）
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

        Map<Long, Set<Long>> staffSkillIdMap = staffSkillRelMapper.selectList(
                        new LambdaQueryWrapper<StaffSkillRel>().in(StaffSkillRel::getStaffId, staffIds))
                .stream()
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

        List<Integer> distinctLoads = new ArrayList<>(new TreeSet<>(
                eligibleIds.stream().map(id -> todayBookedMap.getOrDefault(id, 0)).toList()
        ));

        CommunityInfo community = communityInfoMapper.selectById(order.getCommunityId());
        String communityName = community != null ? community.getCommunityName() : ("社区#" + order.getCommunityId());
        String slotLabel = SLOT_NAME_MAP.getOrDefault(order.getAppointmentSlot(), order.getAppointmentSlot());

        // 5. 逐项打分并生成可解释原因列表
        List<RecommendStaffVO> candidates = new ArrayList<>(eligibleStaff.size());
        for (ServiceStaff staff : eligibleStaff) {
            StaffSchedule slotSched = availableSlotMap.get(staff.getId());
            int remainingQuota = slotSched.getMaxOrders() - slotSched.getBookedOrders();
            int todayCount = todayBookedMap.getOrDefault(staff.getId(), 0);

            BigDecimal avgRating = staff.getAvgRating() != null ? staff.getAvgRating() : new BigDecimal("5.00");
            BigDecimal qualityScore = avgRating.divide(FIVE, 6, RoundingMode.HALF_UP)
                    .multiply(TEN)
                    .setScale(2, RoundingMode.HALF_UP);

            int loadRank = distinctLoads.indexOf(todayCount);
            BigDecimal loadScore = loadRank <= 0 ? new BigDecimal("5.00")
                    : (loadRank == 1 ? new BigDecimal("3.00") : new BigDecimal("1.00"));

            BigDecimal totalScore = WEIGHT_SKILL
                    .add(WEIGHT_COMMUNITY)
                    .add(WEIGHT_SCHEDULE)
                    .add(qualityScore)
                    .add(loadScore)
                    .setScale(2, RoundingMode.HALF_UP);

            List<String> reasons = new ArrayList<>(5);
            if (requiredSkill != null) {
                reasons.add("技能匹配：" + requiredSkill.getSkillName() + "（" + requiredSkill.getSkillCode() + "，+40分）");
            } else {
                reasons.add("技能匹配：该项目无特定资质门槛（+40分）");
            }
            reasons.add("同社区：" + communityName + "（+20分）");
            reasons.add("排班空闲：" + slotLabel + "尚余 " + remainingQuota + " 单（+25分）");
            reasons.add("服务评分：" + avgRating.setScale(2, RoundingMode.HALF_UP) + " 分（+" + qualityScore + "分）");
            reasons.add("负荷均衡：当日已接 " + todayCount + " 单（+" + loadScore.intValue() + "分）");

            RecommendStaffVO vo = new RecommendStaffVO();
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
                .thenComparing(RecommendStaffVO::getAvgRating, Comparator.reverseOrder())
                .thenComparing(RecommendStaffVO::getRemainingQuota, Comparator.reverseOrder())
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
