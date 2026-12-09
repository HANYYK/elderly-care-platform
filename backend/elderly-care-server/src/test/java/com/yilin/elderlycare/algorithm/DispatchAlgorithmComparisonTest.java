package com.yilin.elderlycare.algorithm;

import com.yilin.elderlycare.common.constant.AnalyticsMetricsConstants;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 任务10：派单算法离线对比实验（纯内存构造仿真数据，不连接数据库、不修改业务代码）。
 *
 * <p>默认加 {@code @Disabled} 隔离常规构建，避免拖慢 {@code mvn test}。
 *
 * <p>运行方式一（Maven + JUnit5 临时启用 Disabled 测试）：
 * <pre>
 * mvn test "-Dtest=DispatchAlgorithmComparisonTest" "-Djunit.jupiter.conditions.deactivate=org.junit.jupiter.engine.extension.DisabledCondition"
 * </pre>
 *
 * <p>运行方式二（独立 Java main 入口）：
 * <pre>
 * mvn test-compile
 * java -cp "target/test-classes;target/classes" com.yilin.elderlycare.algorithm.DispatchAlgorithmComparisonTest
 * </pre>
 */
@Disabled("离线派单算法对比实验，不参与常规 mvn test 构建；运行方式见类 Javadoc")
public class DispatchAlgorithmComparisonTest {

    private static final long RANDOM_SEED = 20261208L;
    private static final int COMMUNITY_COUNT = 3;
    private static final int STAFF_PER_COMMUNITY = 12;
    private static final double SKILL_COVERAGE_PROB = 0.60;
    /** 极端缺员消融对照场景：将服务人员单项技能覆盖概率从 60% 下调至 30% */
    private static final double SKILL_COVERAGE_SCARCE = 0.30;
    private static final int SCHEDULE_DAYS = 7;
    private static final int SLOTS_PER_DAY = 3;
    private static final int MAX_ORDERS_PER_SLOT = 2;
    private static final int ORDER_COUNT = 1000;

    private static final BigDecimal WEIGHT_SKILL = new BigDecimal("40.00");
    private static final BigDecimal WEIGHT_COMMUNITY = new BigDecimal("20.00");
    private static final BigDecimal WEIGHT_SCHEDULE = new BigDecimal("25.00");
    private static final BigDecimal FIVE = new BigDecimal("5.0");
    private static final BigDecimal TEN = new BigDecimal("10.0");

    /** 复用任务9公共服务分类常量作为 6 类技能编码集合，避免第二套枚举定义 */
    private static final List<String> SKILL_CODES =
            List.copyOf(AnalyticsMetricsConstants.SERVICE_CATEGORY_LABELS.keySet());

    public static void main(String[] args) throws IOException {
        new DispatchAlgorithmComparisonTest().executeAndExport();
    }

    @Test
    void runComparisonExperiment() throws IOException {
        List<ExperimentReport> reports = executeAndExport();
        assertEquals(2, reports.size());
        for (ExperimentReport report : reports) {
            assertEquals(5, report.metrics().size());
            assertTrue(Files.exists(report.csvPath()));
        }
    }

    /**
     * 执行常规场景（60% 技能覆盖）与极端缺员场景（30% 技能覆盖）两套 5 策略对比仿真并输出 CSV 与控制台报告
     */
    List<ExperimentReport> executeAndExport() throws IOException {
        // 校验与任务9公共完成态口径一致的常量可用（避免独立 main 入口强依赖 JUnit 类）
        if (AnalyticsMetricsConstants.COMPLETED_ORDER_STATUSES.size() != 2) {
            throw new IllegalStateException("COMPLETED_ORDER_STATUSES 口径数量异常");
        }

        ExperimentReport baselineReport = executeScenario(
                SKILL_COVERAGE_PROB,
                resolveCsvOutputPath("dispatch-comparison.csv")
        );
        ExperimentReport scarceReport = executeScenario(
                SKILL_COVERAGE_SCARCE,
                resolveCsvOutputPath("dispatch-comparison-scarce.csv")
        );
        return List.of(baselineReport, scarceReport);
    }

    private ExperimentReport executeScenario(double skillCoverageProb, Path outputCsv) throws IOException {
        SimulationDataset dataset = buildDataset(skillCoverageProb);
        List<StrategySpec> strategies = List.of(
                new StrategySpec("A_RANDOM", "A-随机分配", DispatchAlgorithmComparisonTest::selectRandom),
                new StrategySpec("B_RATING_FIRST", "B-评分优先", DispatchAlgorithmComparisonTest::selectRatingFirst),
                new StrategySpec("C_IDLE_FIRST", "C-空闲优先", DispatchAlgorithmComparisonTest::selectIdleFirst),
                new StrategySpec("D_CURRENT_IMPL", "D-现网实现(约束筛选+评分排序)", DispatchAlgorithmComparisonTest::selectCurrentImpl),
                new StrategySpec("E_ABLATION_SOFT_COMM", "E-消融版(同社区改软加分)", DispatchAlgorithmComparisonTest::selectAblationSoftCommunity)
        );

        List<StrategyMetrics> results = new ArrayList<>(strategies.size());
        for (int idx = 0; idx < strategies.size(); idx++) {
            StrategySpec spec = strategies.get(idx);
            // 每种策略在完全相同的订单序列与全新零占用排班表上回放
            Random strategyRng = new Random(RANDOM_SEED + 1000L + idx);
            SchedulePool pool = new SchedulePool(dataset.staffList().size(), SCHEDULE_DAYS, SLOTS_PER_DAY, MAX_ORDERS_PER_SLOT);
            StrategyMetrics metrics = simulateOneStrategy(spec, dataset.orders(), dataset.staffList(), pool, strategyRng);
            results.add(metrics);
        }

        writeCsv(outputCsv, results);
        printConsoleReport(skillCoverageProb, outputCsv, results);

        return new ExperimentReport(outputCsv, results);
    }

    private SimulationDataset buildDataset(double skillCoverageProb) {
        Random rng = new Random(RANDOM_SEED);

        // 1. 构造 3 个社区 × 12 名服务人员（共 36 人），技能独立按指定覆盖概率生成
        List<SimStaff> staffList = new ArrayList<>(COMMUNITY_COUNT * STAFF_PER_COMMUNITY);
        int staffId = 1;
        for (int comm = 1; comm <= COMMUNITY_COUNT; comm++) {
            for (int i = 0; i < STAFF_PER_COMMUNITY; i++) {
                // 评分在 [3.50, 5.00] 区间均匀分布并保留 2 位小数
                double rawRating = 3.50 + rng.nextDouble() * 1.50;
                BigDecimal avgRating = BigDecimal.valueOf(rawRating)
                        .setScale(AnalyticsMetricsConstants.SATISFACTION_SCALE, RoundingMode.HALF_UP);

                Set<String> skills = new LinkedHashSet<>();
                for (String code : SKILL_CODES) {
                    if (rng.nextDouble() < skillCoverageProb) {
                        skills.add(code);
                    }
                }
                staffList.add(new SimStaff(staffId++, comm, avgRating, Collections.unmodifiableSet(skills)));
            }
        }

        // 2. 生成 1000 笔随机订单（随机社区、随机 6 类技能之一、随机日期 0..6、随机班次 0..2）
        List<SimOrder> orders = new ArrayList<>(ORDER_COUNT);
        for (int id = 1; id <= ORDER_COUNT; id++) {
            int communityId = 1 + rng.nextInt(COMMUNITY_COUNT);
            String requiredSkill = SKILL_CODES.get(rng.nextInt(SKILL_CODES.size()));
            int dayIndex = rng.nextInt(SCHEDULE_DAYS);
            int slotIndex = rng.nextInt(SLOTS_PER_DAY);
            orders.add(new SimOrder(id, communityId, requiredSkill, dayIndex, slotIndex));
        }

        return new SimulationDataset(Collections.unmodifiableList(staffList), Collections.unmodifiableList(orders));
    }

    private StrategyMetrics simulateOneStrategy(StrategySpec spec,
                                                List<SimOrder> orders,
                                                List<SimStaff> staffList,
                                                SchedulePool pool,
                                                Random strategyRng) {
        int assignedCount = 0;
        int skillMatchedCount = 0;
        int sameCommunityCount = 0;
        BigDecimal ratingSum = BigDecimal.ZERO;

        // 用于 D / E 区分度统计：候选池规模、中选总分、单次派单候选分极差
        long candidatePoolSum = 0L;
        long multiCandidateCount = 0L;
        BigDecimal scoreSpreadSum = BigDecimal.ZERO;
        BigDecimal selectedScoreSum = BigDecimal.ZERO;

        for (SimOrder order : orders) {
            Optional<DispatchDecision> opt = spec.strategy().select(order, staffList, pool, strategyRng);
            if (opt.isEmpty()) {
                continue;
            }
            DispatchDecision decision = opt.get();
            SimStaff chosen = decision.staff();

            pool.book(chosen.id(), order.dayIndex(), order.slotIndex());
            assignedCount++;
            if (chosen.skills().contains(order.requiredSkill())) {
                skillMatchedCount++;
            }
            if (chosen.communityId() == order.communityId()) {
                sameCommunityCount++;
            }
            ratingSum = ratingSum.add(chosen.avgRating());

            candidatePoolSum += decision.candidateCount();
            if (decision.selectedScore() != null) {
                selectedScoreSum = selectedScoreSum.add(decision.selectedScore());
            }
            if (decision.candidateCount() >= 2 && decision.scoreSpread() != null) {
                multiCandidateCount++;
                scoreSpreadSum = scoreSpreadSum.add(decision.scoreSpread());
            }
        }

        double skillMatchRate = assignedCount == 0 ? 0.0 : (double) skillMatchedCount / assignedCount;
        double avgRating = assignedCount == 0 ? 0.0
                : ratingSum.doubleValue() / assignedCount;
        double unassignedRate = (double) (orders.size() - assignedCount) / orders.size();
        double avgIdleUtilization = (double) pool.totalBooked() / pool.totalCapacity();
        double sameCommunityRate = assignedCount == 0 ? 0.0 : (double) sameCommunityCount / assignedCount;
        double loadStdDev = computePopulationStdDev(pool.staffTotalBookedList());

        double avgCandidatePoolSize = assignedCount == 0 ? 0.0 : (double) candidatePoolSum / assignedCount;
        double avgSelectedScore = assignedCount == 0 ? 0.0 : selectedScoreSum.doubleValue() / assignedCount;
        double avgScoreSpread = multiCandidateCount == 0 ? 0.0 : scoreSpreadSum.doubleValue() / multiCandidateCount;

        return new StrategyMetrics(
                spec.code(),
                spec.label(),
                assignedCount,
                skillMatchRate,
                avgRating,
                loadStdDev,
                unassignedRate,
                avgIdleUtilization,
                sameCommunityRate,
                avgCandidatePoolSize,
                avgSelectedScore,
                avgScoreSpread
        );
    }

    /** 策略 A：在当日该班次有空档的在岗人员中随机分配 */
    private static Optional<DispatchDecision> selectRandom(SimOrder order,
                                                           List<SimStaff> allStaff,
                                                           SchedulePool pool,
                                                           Random rng) {
        List<SimStaff> candidates = allStaff.stream()
                .filter(s -> pool.hasCapacity(s.id(), order.dayIndex(), order.slotIndex()))
                .toList();
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        SimStaff chosen = candidates.get(rng.nextInt(candidates.size()));
        return Optional.of(new DispatchDecision(chosen, candidates.size(), null, null));
    }

    /** 策略 B：在当日该班次有空档的在岗人员中按 avg_rating 降序取第一 */
    private static Optional<DispatchDecision> selectRatingFirst(SimOrder order,
                                                                List<SimStaff> allStaff,
                                                                SchedulePool pool,
                                                                Random rng) {
        List<SimStaff> candidates = allStaff.stream()
                .filter(s -> pool.hasCapacity(s.id(), order.dayIndex(), order.slotIndex()))
                .sorted(Comparator.comparing(SimStaff::avgRating).reversed()
                        .thenComparingInt(SimStaff::id))
                .toList();
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new DispatchDecision(candidates.get(0), candidates.size(), null, null));
    }

    /** 策略 C：在当日该班次有空档的在岗人员中按当日已接单数升序取第一（先到先得） */
    private static Optional<DispatchDecision> selectIdleFirst(SimOrder order,
                                                              List<SimStaff> allStaff,
                                                              SchedulePool pool,
                                                              Random rng) {
        List<SimStaff> candidates = allStaff.stream()
                .filter(s -> pool.hasCapacity(s.id(), order.dayIndex(), order.slotIndex()))
                .sorted(Comparator
                        .comparingInt((SimStaff s) -> pool.dayBooked(s.id(), order.dayIndex()))
                        .thenComparingInt(SimStaff::id))
                .toList();
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new DispatchDecision(candidates.get(0), candidates.size(), null, null));
    }

    /** 策略 D：现网实现（硬过滤：技能 + 同社区 + 排班空闲；打分公式严格对齐 StaffRecommendService） */
    private static Optional<DispatchDecision> selectCurrentImpl(SimOrder order,
                                                                List<SimStaff> allStaff,
                                                                SchedulePool pool,
                                                                Random rng) {
        List<SimStaff> eligible = allStaff.stream()
                .filter(s -> s.communityId() == order.communityId())
                .filter(s -> s.skills().contains(order.requiredSkill()))
                .filter(s -> pool.hasCapacity(s.id(), order.dayIndex(), order.slotIndex()))
                .toList();
        return scoreAndPickBest(order, eligible, pool);
    }

    /** 策略 E：消融版（硬过滤：技能 + 排班空闲；同社区从硬过滤改为软加分 +20） */
    private static Optional<DispatchDecision> selectAblationSoftCommunity(SimOrder order,
                                                                          List<SimStaff> allStaff,
                                                                          SchedulePool pool,
                                                                          Random rng) {
        List<SimStaff> eligible = allStaff.stream()
                .filter(s -> s.skills().contains(order.requiredSkill()))
                .filter(s -> pool.hasCapacity(s.id(), order.dayIndex(), order.slotIndex()))
                .toList();
        return scoreAndPickBest(order, eligible, pool);
    }

    /** 复用 StaffRecommendService 的逐项打分与 Tie-breaker 逻辑 */
    private static Optional<DispatchDecision> scoreAndPickBest(SimOrder order,
                                                               List<SimStaff> eligible,
                                                               SchedulePool pool) {
        if (eligible.isEmpty()) {
            return Optional.empty();
        }

        // 与 StaffRecommendService 一致：按候选人当日在岗接单数去重升序分档（5 / 3 / 1 分）
        List<Integer> distinctLoads = new ArrayList<>(new TreeSet<>(
                eligible.stream().map(s -> pool.dayBooked(s.id(), order.dayIndex())).toList()
        ));

        List<ScoredStaff> scored = new ArrayList<>(eligible.size());
        for (SimStaff staff : eligible) {
            int remainingQuota = pool.remainingQuota(staff.id(), order.dayIndex(), order.slotIndex());
            int todayCount = pool.dayBooked(staff.id(), order.dayIndex());

            BigDecimal communityScore = staff.communityId() == order.communityId()
                    ? WEIGHT_COMMUNITY
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

            BigDecimal qualityScore = staff.avgRating()
                    .divide(FIVE, 6, RoundingMode.HALF_UP)
                    .multiply(TEN)
                    .setScale(2, RoundingMode.HALF_UP);

            int loadRank = distinctLoads.indexOf(todayCount);
            BigDecimal loadScore = loadRank <= 0 ? new BigDecimal("5.00")
                    : (loadRank == 1 ? new BigDecimal("3.00") : new BigDecimal("1.00"));

            BigDecimal totalScore = WEIGHT_SKILL
                    .add(communityScore)
                    .add(WEIGHT_SCHEDULE)
                    .add(qualityScore)
                    .add(loadScore)
                    .setScale(2, RoundingMode.HALF_UP);

            scored.add(new ScoredStaff(staff, totalScore, remainingQuota));
        }

        scored.sort(Comparator
                .comparing(ScoredStaff::totalScore).reversed()
                .thenComparing(ss -> ss.staff().avgRating(), Comparator.reverseOrder())
                .thenComparing(ScoredStaff::remainingQuota, Comparator.reverseOrder())
                .thenComparingInt(ss -> ss.staff().id()));

        ScoredStaff best = scored.get(0);
        ScoredStaff worst = scored.get(scored.size() - 1);
        BigDecimal spread = best.totalScore().subtract(worst.totalScore());

        return Optional.of(new DispatchDecision(best.staff(), scored.size(), best.totalScore(), spread));
    }

    private static double computePopulationStdDev(int[] values) {
        if (values.length == 0) {
            return 0.0;
        }
        double sum = 0.0;
        for (int v : values) {
            sum += v;
        }
        double mean = sum / values.length;
        double sqSum = 0.0;
        for (int v : values) {
            double diff = v - mean;
            sqSum += diff * diff;
        }
        return Math.sqrt(sqSum / values.length);
    }

    private Path resolveCsvOutputPath(String fileName) {
        Path current = Paths.get("").toAbsolutePath().normalize();
        for (int depth = 0; depth < 6 && current != null; depth++) {
            if (Files.isDirectory(current.resolve("docs"))) {
                return current.resolve("docs").resolve("data").resolve(fileName);
            }
            current = current.getParent();
        }
        throw new IllegalStateException("未能定位包含 docs 目录的项目根目录");
    }

    private void writeCsv(Path csvPath, List<StrategyMetrics> metrics) throws IOException {
        Files.createDirectories(csvPath.getParent());
        StringBuilder sb = new StringBuilder();
        sb.append("strategy,skillMatchRate,avgRating,loadStdDev,unassignedRate,avgIdleUtilization,sameCommunityRate\n");
        for (StrategyMetrics m : metrics) {
            sb.append(m.strategy()).append(',')
                    .append(format4(m.skillMatchRate())).append(',')
                    .append(format4(m.avgRating())).append(',')
                    .append(format4(m.loadStdDev())).append(',')
                    .append(format4(m.unassignedRate())).append(',')
                    .append(format4(m.avgIdleUtilization())).append(',')
                    .append(format4(m.sameCommunityRate())).append('\n');
        }
        Files.writeString(csvPath, sb.toString(), StandardCharsets.UTF_8);
    }

    private void printConsoleReport(double skillCoverageProb, Path csvPath, List<StrategyMetrics> results) {
        System.out.printf(Locale.ROOT,
                "=== 派单算法对比实验结果 (seed=%d, skillCoverage=%.2f) ===%n",
                RANDOM_SEED, skillCoverageProb);
        System.out.println("CSV 输出路径: " + csvPath);
        System.out.println("strategy | skillMatchRate | avgRating | loadStdDev | unassignedRate | avgIdleUtilization | sameCommunityRate | avgPoolSize | avgSpread");
        for (StrategyMetrics m : results) {
            System.out.printf(Locale.ROOT,
                    "%s | %.4f | %.4f | %.4f | %.4f | %.4f | %.4f | %.2f | %.2f%n",
                    m.strategy(), m.skillMatchRate(), m.avgRating(), m.loadStdDev(),
                    m.unassignedRate(), m.avgIdleUtilization(), m.sameCommunityRate(),
                    m.avgCandidatePoolSize(), m.avgScoreSpread());
        }

        StrategyMetrics d = results.get(3);
        StrategyMetrics e = results.get(4);
        double fixedPartD = 85.00;
        double fixedRatioOfMax = fixedPartD / 100.0;
        double fixedRatioOfAvgSelected = d.avgSelectedScore() > 0 ? fixedPartD / d.avgSelectedScore() : 0.0;

        System.out.println("\n=== 区分度与消融分析 ===");
        System.out.printf(Locale.ROOT,
                "D 策略固定常数分: 85.00 (占满分 %.2f%%, 占实测中选均分 %.2f 分的 %.2f%%); 动态排序空间仅 15.00 分; 平均候选池 %.2f 人, 候选分极差均值 %.2f 分%n",
                fixedRatioOfMax * 100.0, d.avgSelectedScore(), fixedRatioOfAvgSelected * 100.0,
                d.avgCandidatePoolSize(), d.avgScoreSpread());
        System.out.printf(Locale.ROOT,
                "E 策略固定常数分: 65.00 (占满分 65.00%%); 动态空间 35.00 分; 平均候选池 %.2f 人, 候选分极差均值 %.2f 分%n",
                e.avgCandidatePoolSize(), e.avgScoreSpread());
        System.out.printf(Locale.ROOT,
                "D -> E 变化: unassignedRate %.4f -> %.4f (差值 %.4f), sameCommunityRate %.4f -> %.4f (差值 %.4f)%n",
                d.unassignedRate(), e.unassignedRate(), e.unassignedRate() - d.unassignedRate(),
                d.sameCommunityRate(), e.sameCommunityRate(), e.sameCommunityRate() - d.sameCommunityRate());
    }

    private static String format4(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }

    @FunctionalInterface
    interface DispatchStrategy {
        Optional<DispatchDecision> select(SimOrder order, List<SimStaff> allStaff, SchedulePool pool, Random strategyRng);
    }

    record StrategySpec(String code, String label, DispatchStrategy strategy) {
    }

    record SimStaff(int id, int communityId, BigDecimal avgRating, Set<String> skills) {
    }

    record SimOrder(int id, int communityId, String requiredSkill, int dayIndex, int slotIndex) {
    }

    record ScoredStaff(SimStaff staff, BigDecimal totalScore, int remainingQuota) {
    }

    record DispatchDecision(SimStaff staff, int candidateCount, BigDecimal selectedScore, BigDecimal scoreSpread) {
    }

    record StrategyMetrics(
            String strategy,
            String label,
            int assignedCount,
            double skillMatchRate,
            double avgRating,
            double loadStdDev,
            double unassignedRate,
            double avgIdleUtilization,
            double sameCommunityRate,
            double avgCandidatePoolSize,
            double avgSelectedScore,
            double avgScoreSpread
    ) {
    }

    record SimulationDataset(List<SimStaff> staffList, List<SimOrder> orders) {
    }

    record ExperimentReport(Path csvPath, List<StrategyMetrics> metrics) {
    }

    /**
     * 纯内存排班容量池（staffIndex 0-based，跟踪每日每班次已占单数）
     */
    static final class SchedulePool {
        private final int staffCount;
        private final int days;
        private final int slotsPerDay;
        private final int maxPerSlot;
        private final int[][][] booked;
        private final int[] staffTotalBooked;
        private int totalBooked = 0;

        SchedulePool(int staffCount, int days, int slotsPerDay, int maxPerSlot) {
            this.staffCount = staffCount;
            this.days = days;
            this.slotsPerDay = slotsPerDay;
            this.maxPerSlot = maxPerSlot;
            this.booked = new int[staffCount][days][slotsPerDay];
            this.staffTotalBooked = new int[staffCount];
        }

        boolean hasCapacity(int staffId, int dayIndex, int slotIndex) {
            return booked[staffId - 1][dayIndex][slotIndex] < maxPerSlot;
        }

        int remainingQuota(int staffId, int dayIndex, int slotIndex) {
            return maxPerSlot - booked[staffId - 1][dayIndex][slotIndex];
        }

        int dayBooked(int staffId, int dayIndex) {
            int sum = 0;
            for (int s = 0; s < slotsPerDay; s++) {
                sum += booked[staffId - 1][dayIndex][s];
            }
            return sum;
        }

        void book(int staffId, int dayIndex, int slotIndex) {
            int idx = staffId - 1;
            if (booked[idx][dayIndex][slotIndex] >= maxPerSlot) {
                throw new IllegalStateException("排班超卖: staffId=" + staffId);
            }
            booked[idx][dayIndex][slotIndex]++;
            staffTotalBooked[idx]++;
            totalBooked++;
        }

        int totalBooked() {
            return totalBooked;
        }

        int totalCapacity() {
            return staffCount * days * slotsPerDay * maxPerSlot;
        }

        int[] staffTotalBookedList() {
            return staffTotalBooked;
        }
    }
}
