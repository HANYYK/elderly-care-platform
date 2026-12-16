<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import * as echarts from 'echarts/core';
import type { EChartsType } from 'echarts/core';
import { BarChart, LineChart, PieChart } from 'echarts/charts';
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';
import {
  ArrowRight,
  Clock,
  DocumentChecked,
  Histogram,
  Refresh,
  Star,
} from '@element-plus/icons-vue';
import {
  escapeHtml,
  formatDateTime,
  type BusinessDashboard,
  type CommunityComparisonItem,
} from '@shared/index';
import { getBusinessDashboardApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';
import PageContainer from '@/components/PageContainer.vue';
import StatusDot from '@/components/StatusDot.vue';

echarts.use([
  BarChart,
  LineChart,
  PieChart,
  GridComponent,
  LegendComponent,
  TooltipComponent,
  CanvasRenderer,
]);

const router = useRouter();
const authStore = useAuthStore();

const loading = ref(false);
const dashboard = ref<BusinessDashboard | null>(null);

const trendChartRef = ref<HTMLDivElement | null>(null);
const categoryChartRef = ref<HTMLDivElement | null>(null);
const staffChartRef = ref<HTMLDivElement | null>(null);
const satisfactionChartRef = ref<HTMLDivElement | null>(null);

let trendChart: EChartsType | null = null;
let categoryChart: EChartsType | null = null;
let staffChart: EChartsType | null = null;
let satisfactionChart: EChartsType | null = null;
let resizeObserver: ResizeObserver | null = null;
let resizeRafId: number | null = null;
let isUnmounted = false;

const hasTrendData = computed(() =>
  Boolean(dashboard.value?.orderTrend.some((item) => item.total > 0 || item.completed > 0))
);
const hasCategoryData = computed(() => (dashboard.value?.categoryDistribution.length ?? 0) > 0);
const hasStaffLoadData = computed(() => (dashboard.value?.staffLoadTop.length ?? 0) > 0);
const hasSatisfactionData = computed(() =>
  Boolean(dashboard.value?.satisfactionDistribution.some((item) => item.count > 0))
);

// 仅当接口明确返回 communityComparison 字段时才渲染社区对比板块（DISPATCHER 角色不返回该键）
const showCommunityComparison = computed(
  () => dashboard.value?.communityComparison !== undefined
);

const headerDescription = computed(
  () =>
    `你好，${authStore.user?.realName || authStore.user?.username || '用户'} · 当前数据范围：${
      authStore.user?.communityName || '全平台（全部社区）'
    }`
);

const completionRateText = computed(() => {
  const kpi = dashboard.value?.kpi;
  if (!kpi || kpi.monthOrderCount === 0) {
    return '本月暂无下单记录';
  }
  const rate = ((kpi.monthCompletedCount / kpi.monthOrderCount) * 100).toFixed(1);
  return `当月完成率 ${rate}%`;
});

const growthRateInfo = computed(() => {
  const rate = dashboard.value?.kpi.orderGrowthRate;
  if (rate === null || rate === undefined) {
    return { text: '上月无基数', cls: 'muted' };
  }
  if (rate > 0) {
    return { text: `较上月 ↑ ${rate.toFixed(1)}%`, cls: 'neutral' };
  }
  if (rate < 0) {
    return { text: `较上月 ↓ ${Math.abs(rate).toFixed(1)}%`, cls: 'neutral' };
  }
  return { text: '较上月持平 0.0%', cls: 'muted' };
});

function disposeChart(instance: EChartsType | null): null {
  instance?.dispose();
  return null;
}

function renderTrendChart() {
  if (!hasTrendData.value || !trendChartRef.value || !dashboard.value) {
    trendChart = disposeChart(trendChart);
    return;
  }
  if (!trendChart) {
    trendChart = echarts.init(trendChartRef.value);
  }
  const list = dashboard.value.orderTrend;
  const xLabels = list.map((item) => item.date.slice(5));
  const fullDates = list.map((item) => item.date);

  trendChart.setOption({
    animation: true,
    animationDuration: 550,
    animationEasing: 'cubicOut',
    color: ['#0f766e', '#87bbb6'],
    tooltip: {
      trigger: 'axis',
      formatter: (params: unknown) => {
        const items = Array.isArray(params) ? params : [];
        if (items.length === 0) return '';
        const idx = (items[0] as { dataIndex: number }).dataIndex;
        const lines = [`<strong>${fullDates[idx] ?? ''}</strong>`];
        for (const p of items as Array<{ marker: string; seriesName: string; value: number }>) {
          lines.push(`${p.marker}${escapeHtml(p.seriesName)}：${p.value} 单`);
        }
        return lines.join('<br/>');
      },
    },
    legend: {
      top: 0,
      right: 8,
      itemWidth: 10,
      itemHeight: 8,
      textStyle: { color: '#4b5563', fontSize: 12 },
    },
    grid: { top: 38, right: 20, bottom: 24, left: 14, containLabel: true },
    xAxis: {
      type: 'category',
      boundaryGap: true,
      data: xLabels,
      axisLabel: { color: '#4b5563', fontSize: 12 },
      axisLine: { lineStyle: { color: '#e5e7eb' } },
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: { color: '#4b5563', fontSize: 12 },
      splitLine: { lineStyle: { color: '#f3f4f6' } },
    },
    series: [
      {
        name: '已完成',
        type: 'bar',
        barMaxWidth: 14,
        itemStyle: {
          color: '#87bbb6',
          borderRadius: [4, 4, 0, 0],
        },
        data: list.map((item) => item.completed),
      },
      {
        name: '总订单',
        type: 'line',
        smooth: false,
        symbolSize: 5,
        lineStyle: { width: 2.5, color: '#0f766e' },
        itemStyle: { color: '#0f766e' },
        data: list.map((item) => item.total),
      },
    ],
  });
}

function renderCategoryChart() {
  if (!hasCategoryData.value || !categoryChartRef.value || !dashboard.value) {
    categoryChart = disposeChart(categoryChart);
    return;
  }
  if (!categoryChart) {
    categoryChart = echarts.init(categoryChartRef.value);
  }
  const data = dashboard.value.categoryDistribution.map((item) => ({
    name: item.label,
    value: item.count,
  }));

  categoryChart.setOption({
    animation: true,
    animationDuration: 550,
    animationEasing: 'cubicOut',
    color: ['#0f766e', '#2563eb', '#d97706', '#7c3aed', '#e11d48', '#64748b'],
    tooltip: {
      trigger: 'item',
      formatter: '{b}：{c} 单 ({d}%)',
    },
    legend: {
      bottom: 0,
      icon: 'circle',
      itemWidth: 10,
      itemHeight: 10,
      textStyle: { color: '#4b5563', fontSize: 12 },
    },
    series: [
      {
        name: '服务类型',
        type: 'pie',
        radius: ['46%', '70%'],
        center: ['50%', '43%'],
        avoidLabelOverlap: true,
        itemStyle: {
          borderRadius: 6,
          borderColor: '#ffffff',
          borderWidth: 2,
        },
        label: {
          show: true,
          formatter: '{b}\n{c}单',
          color: '#4b5563',
          fontSize: 12,
        },
        data,
      },
    ],
  });
}

function renderStaffChart() {
  if (!hasStaffLoadData.value || !staffChartRef.value || !dashboard.value) {
    staffChart = disposeChart(staffChart);
    return;
  }
  if (!staffChart) {
    staffChart = echarts.init(staffChartRef.value);
  }
  // ECharts 横向柱状图类目自下而上绘制，反转数组使第 1 名位于最上方
  const reversed = [...dashboard.value.staffLoadTop].reverse();

  staffChart.setOption({
    animation: true,
    animationDuration: 550,
    animationEasing: 'cubicOut',
    color: ['#0f766e'],
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (params: unknown) => {
        const list = Array.isArray(params) ? params : [];
        if (list.length === 0) return '';
        const idx = (list[0] as { dataIndex: number }).dataIndex;
        const item = reversed[idx];
        if (!item) return '';
        const ratingText =
          item.avgRating !== null && item.avgRating !== undefined
            ? `${item.avgRating.toFixed(2)} 分`
            : '暂无评分';
        return `${escapeHtml(item.staffName)}<br/>在手派单：${item.orderCount} 单<br/>服务评分：${ratingText}`;
      },
    },
    grid: { top: 16, right: 44, bottom: 20, left: 16, containLabel: true },
    xAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: { color: '#4b5563', fontSize: 12 },
      splitLine: { lineStyle: { color: '#f3f4f6' } },
    },
    yAxis: {
      type: 'category',
      data: reversed.map((item) => item.staffName),
      axisLabel: { color: '#4b5563', fontSize: 12 },
      axisLine: { lineStyle: { color: '#e5e7eb' } },
    },
    series: [
      {
        name: '在手单量',
        type: 'bar',
        barMaxWidth: 22,
        itemStyle: {
          borderRadius: [0, 6, 6, 0],
          color: '#0f766e',
        },
        label: {
          show: true,
          position: 'right',
          formatter: '{c} 单',
          color: '#4b5563',
          fontSize: 12,
        },
        data: reversed.map((item) => item.orderCount),
      },
    ],
  });
}

function renderSatisfactionChart() {
  if (!hasSatisfactionData.value || !satisfactionChartRef.value || !dashboard.value) {
    satisfactionChart = disposeChart(satisfactionChart);
    return;
  }
  if (!satisfactionChart) {
    satisfactionChart = echarts.init(satisfactionChartRef.value);
  }
  const dist = dashboard.value.satisfactionDistribution;

  satisfactionChart.setOption({
    animation: true,
    animationDuration: 550,
    animationEasing: 'cubicOut',
    color: ['#0f766e'],
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: '{b}：{c} 条评价',
    },
    grid: { top: 28, right: 18, bottom: 24, left: 16, containLabel: true },
    xAxis: {
      type: 'category',
      data: dist.map((item) => `${item.score} 分`),
      axisLabel: { color: '#4b5563', fontSize: 12 },
      axisLine: { lineStyle: { color: '#e5e7eb' } },
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: { color: '#4b5563', fontSize: 12 },
      splitLine: { lineStyle: { color: '#f3f4f6' } },
    },
    series: [
      {
        name: '评价数',
        type: 'bar',
        barMaxWidth: 34,
        itemStyle: {
          borderRadius: [6, 6, 0, 0],
          color: '#0f766e',
        },
        label: {
          show: true,
          position: 'top',
          color: '#4b5563',
          fontSize: 12,
        },
        data: dist.map((item) => item.count),
      },
    ],
  });
}

function renderAllCharts() {
  renderTrendChart();
  renderCategoryChart();
  renderStaffChart();
  renderSatisfactionChart();
}

function handleResize() {
  if (resizeRafId !== null) {
    cancelAnimationFrame(resizeRafId);
  }
  resizeRafId = requestAnimationFrame(() => {
    resizeRafId = null;
    if (isUnmounted) return;
    trendChart?.resize();
    categoryChart?.resize();
    staffChart?.resize();
    satisfactionChart?.resize();
  });
}

function bindResizeObservers() {
  if (typeof ResizeObserver === 'undefined') return;
  resizeObserver?.disconnect();
  resizeObserver = new ResizeObserver(() => {
    handleResize();
  });
  for (const el of [
    trendChartRef.value,
    categoryChartRef.value,
    staffChartRef.value,
    satisfactionChartRef.value,
  ]) {
    if (el) {
      resizeObserver.observe(el);
    }
  }
}

function goOrdersWithStatus(orderStatus: string) {
  router.push({ path: '/orders', query: { orderStatus } });
}

function formatCommunityRate(row: CommunityComparisonItem): string {
  if (!row.orderCount) return '0.0%';
  return `${((row.completedCount / row.orderCount) * 100).toFixed(1)}%`;
}

async function loadData() {
  loading.value = true;
  try {
    const res = await getBusinessDashboardApi();
    if (isUnmounted) return;
    dashboard.value = res.data;
  } catch {
    // 统一由 http 拦截器提示
  } finally {
    loading.value = false;
    if (!isUnmounted) {
      await nextTick();
      if (!isUnmounted) {
        renderAllCharts();
        bindResizeObservers();
      }
    }
  }
}

onMounted(() => {
  window.addEventListener('resize', handleResize);
  loadData();
});

onUnmounted(() => {
  isUnmounted = true;
  if (resizeRafId !== null) {
    cancelAnimationFrame(resizeRafId);
    resizeRafId = null;
  }
  window.removeEventListener('resize', handleResize);
  resizeObserver?.disconnect();
  resizeObserver = null;
  trendChart = disposeChart(trendChart);
  categoryChart = disposeChart(categoryChart);
  staffChart = disposeChart(staffChart);
  satisfactionChart = disposeChart(satisfactionChart);
});
</script>

<template>
  <PageContainer title="运营概览" :description="headerDescription">
    <template #actions>
      <el-button :icon="Refresh" :loading="loading" @click="loadData">刷新数据</el-button>
    </template>

    <el-skeleton :loading="loading && !dashboard" animated>
      <template #template>
        <div class="kpi-grid skeleton-gap">
          <div v-for="i in 4" :key="i" class="kpi-card yilin-card">
            <el-skeleton-item variant="text" style="width: 48%; margin-bottom: 14px" />
            <el-skeleton-item variant="h1" style="width: 36%; height: 28px; margin-bottom: 10px" />
            <el-skeleton-item variant="text" style="width: 65%" />
          </div>
        </div>
        <div class="charts-grid skeleton-gap">
          <div v-for="i in 4" :key="i" class="panel-card yilin-card">
            <el-skeleton-item variant="text" style="width: 35%; margin-bottom: 16px" />
            <el-skeleton-item variant="rect" style="width: 100%; height: 260px" />
          </div>
        </div>
      </template>

      <template #default>
        <section class="kpi-grid" aria-label="业务核心指标">
          <div class="kpi-card yilin-card" :class="{ 'is-refreshing': loading }">
            <div class="kpi-head">
              <span class="kpi-label">本月订单量</span>
              <span class="kpi-icon-badge primary">
                <el-icon class="kpi-icon"><Histogram /></el-icon>
              </span>
            </div>
            <div class="kpi-value">{{ dashboard?.kpi.monthOrderCount ?? 0 }}</div>
            <div class="kpi-foot" :class="`trend-${growthRateInfo.cls}`">
              {{ growthRateInfo.text }}
            </div>
          </div>

          <div class="kpi-card yilin-card" :class="{ 'is-refreshing': loading }">
            <div class="kpi-head">
              <span class="kpi-label">本月已完成</span>
              <span class="kpi-icon-badge success">
                <el-icon class="kpi-icon"><DocumentChecked /></el-icon>
              </span>
            </div>
            <div class="kpi-value">{{ dashboard?.kpi.monthCompletedCount ?? 0 }}</div>
            <div class="kpi-foot">{{ completionRateText }}</div>
          </div>

          <div class="kpi-card yilin-card" :class="{ 'is-refreshing': loading }">
            <div class="kpi-head">
              <span class="kpi-label">当前待处理</span>
              <span class="kpi-icon-badge warn">
                <el-icon class="kpi-icon"><Clock /></el-icon>
              </span>
            </div>
            <div class="kpi-value">{{ dashboard?.kpi.pendingOrderCount ?? 0 }}</div>
            <div class="kpi-foot">含待审核、待派单、服务中及待确认</div>
          </div>

          <div class="kpi-card yilin-card" :class="{ 'is-refreshing': loading }">
            <div class="kpi-head">
              <span class="kpi-label">本月平均满意度</span>
              <span class="kpi-icon-badge star">
                <el-icon class="kpi-icon"><Star /></el-icon>
              </span>
            </div>
            <div class="kpi-value">
              <template v-if="dashboard?.kpi.avgSatisfaction !== null && dashboard?.kpi.avgSatisfaction !== undefined">
                {{ dashboard.kpi.avgSatisfaction.toFixed(2) }}
                <span class="kpi-unit">分</span>
              </template>
              <span v-else class="kpi-empty-value">暂无评价</span>
            </div>
            <div class="kpi-foot">基于本月服务评价总体满意度计算</div>
          </div>
        </section>

        <section class="charts-grid" aria-label="业务运营图表">
          <div class="panel-card yilin-card">
            <div class="panel-header">
              <h2 class="panel-title">近 30 天订单趋势</h2>
              <span class="panel-sub">总下单 vs 已完成</span>
            </div>
            <div v-if="hasTrendData" ref="trendChartRef" class="chart-box" />
            <div v-else class="chart-empty">
              <el-empty description="暂无数据" :image-size="68" />
            </div>
          </div>

          <div class="panel-card yilin-card">
            <div class="panel-header">
              <h2 class="panel-title">服务类型占比</h2>
              <span class="panel-sub">全量有效订单分布</span>
            </div>
            <div v-if="hasCategoryData" ref="categoryChartRef" class="chart-box" />
            <div v-else class="chart-empty">
              <el-empty description="暂无数据" :image-size="68" />
            </div>
          </div>

          <div class="panel-card yilin-card">
            <div class="panel-header">
              <h2 class="panel-title">人员负荷 Top 5</h2>
              <span class="panel-sub">待接单与已接单在手单量</span>
            </div>
            <div v-if="hasStaffLoadData" ref="staffChartRef" class="chart-box" />
            <div v-else class="chart-empty">
              <el-empty description="暂无数据" :image-size="68" />
            </div>
          </div>

          <div class="panel-card yilin-card">
            <div class="panel-header">
              <h2 class="panel-title">服务满意度分布（1–5 分）</h2>
              <span class="panel-sub">历史累计评价星级统计</span>
            </div>
            <div v-if="hasSatisfactionData" ref="satisfactionChartRef" class="chart-box" />
            <div v-else class="chart-empty">
              <el-empty description="暂无数据" :image-size="68" />
            </div>
          </div>
        </section>

        <section v-if="showCommunityComparison" class="panel-card yilin-card">
          <div class="panel-header">
            <h2 class="panel-title">社区运营对比</h2>
            <span class="panel-sub">全平台各社区服务规模与满意度</span>
          </div>
          <el-table
            v-if="(dashboard?.communityComparison?.length ?? 0) > 0"
            :data="dashboard?.communityComparison ?? []"
            size="small"
            stripe
            style="width: 100%"
          >
            <el-table-column prop="communityName" label="社区名称" min-width="160" />
            <el-table-column prop="orderCount" label="订单总数" width="110" align="right" />
            <el-table-column prop="completedCount" label="已完成数" width="110" align="right" />
            <el-table-column label="完成率" width="110" align="right">
              <template #default="{ row }">{{ formatCommunityRate(row) }}</template>
            </el-table-column>
            <el-table-column label="平均满意度" width="130" align="right">
              <template #default="{ row }">
                <span v-if="row.avgSatisfaction !== null && row.avgSatisfaction !== undefined">
                  {{ Number(row.avgSatisfaction).toFixed(2) }} 分
                </span>
                <span v-else class="muted-text">暂无评价</span>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-else description="暂无数据" :image-size="60" />
        </section>

        <section class="pending-grid" aria-label="待办任务预览">
          <div class="panel-card pending-card is-review yilin-card">
            <div class="panel-header">
              <div class="pending-title-group">
                <StatusDot label="待审核订单" tone="warning" />
                <span class="status-pill pill-review">
                  {{ dashboard?.pendingPreview.reviews.length ?? 0 }} 条待审
                </span>
              </div>
              <el-button
                link
                type="primary"
                @click="goOrdersWithStatus('PENDING_REVIEW')"
              >
                查看全部
                <el-icon class="el-icon--right"><ArrowRight /></el-icon>
              </el-button>
            </div>
            <el-table
              v-if="(dashboard?.pendingPreview.reviews.length ?? 0) > 0"
              :data="dashboard?.pendingPreview.reviews ?? []"
              size="default"
              row-class-name="clickable-row"
              style="width: 100%"
              @row-click="() => goOrdersWithStatus('PENDING_REVIEW')"
            >
              <el-table-column prop="orderNo" label="订单编号" min-width="145" show-overflow-tooltip>
                <template #default="{ row }">
                  <span class="mono-code">{{ row.orderNo }}</span>
                </template>
              </el-table-column>
              <el-table-column prop="elderName" label="老人姓名" min-width="92" show-overflow-tooltip />
              <el-table-column
                prop="serviceItemName"
                label="服务项目"
                min-width="130"
                show-overflow-tooltip
              />
              <el-table-column label="下单时间" min-width="150" show-overflow-tooltip>
                <template #default="{ row }">
                  <span class="num-tabular">{{ formatDateTime(row.createTime) }}</span>
                </template>
              </el-table-column>
            </el-table>
            <el-empty v-else description="暂无待审核订单" :image-size="56" />
          </div>

          <div class="panel-card pending-card is-dispatch yilin-card">
            <div class="panel-header">
              <div class="pending-title-group">
                <StatusDot label="待派单订单" tone="primary" />
                <span class="status-pill pill-dispatch">
                  {{ dashboard?.pendingPreview.dispatches.length ?? 0 }} 条待派
                </span>
              </div>
              <el-button
                link
                type="primary"
                @click="goOrdersWithStatus('PENDING_DISPATCH')"
              >
                查看全部
                <el-icon class="el-icon--right"><ArrowRight /></el-icon>
              </el-button>
            </div>
            <el-table
              v-if="(dashboard?.pendingPreview.dispatches.length ?? 0) > 0"
              :data="dashboard?.pendingPreview.dispatches ?? []"
              size="default"
              row-class-name="clickable-row"
              style="width: 100%"
              @row-click="() => goOrdersWithStatus('PENDING_DISPATCH')"
            >
              <el-table-column prop="orderNo" label="订单编号" min-width="145" show-overflow-tooltip>
                <template #default="{ row }">
                  <span class="mono-code">{{ row.orderNo }}</span>
                </template>
              </el-table-column>
              <el-table-column prop="elderName" label="老人姓名" min-width="92" show-overflow-tooltip />
              <el-table-column
                prop="serviceItemName"
                label="服务项目"
                min-width="130"
                show-overflow-tooltip
              />
              <el-table-column label="下单时间" min-width="150" show-overflow-tooltip>
                <template #default="{ row }">
                  <span class="num-tabular">{{ formatDateTime(row.createTime) }}</span>
                </template>
              </el-table-column>
            </el-table>
            <el-empty v-else description="暂无待派单订单" :image-size="56" />
          </div>
        </section>
      </template>
    </el-skeleton>
  </PageContainer>
</template>

<style scoped>
.welcome-bar {
  padding: var(--yilin-space-4) var(--yilin-space-5);
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--yilin-space-3);
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.04);
}

.welcome-title {
  margin: 0;
  font-size: var(--yilin-font-xl);
  font-weight: 700;
  color: var(--yilin-text-primary);
}

.welcome-sub {
  margin: var(--yilin-space-1) 0 0;
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
}

.welcome-actions {
  display: flex;
  align-items: center;
  gap: var(--yilin-space-3);
}

.skeleton-gap {
  margin-bottom: var(--yilin-space-4);
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--yilin-space-4);
  align-items: stretch;
}

.kpi-card {
  padding: var(--yilin-space-4) var(--yilin-space-5);
  min-inline-size: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.04);
  transition: box-shadow 0.2s ease, border-color 0.2s ease, transform 0.2s ease;
}

.kpi-card:hover {
  border-color: var(--el-color-primary-light-5);
  box-shadow: 0 6px 16px rgba(15, 118, 110, 0.08);
  transform: translateY(-1px);
}

.kpi-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--yilin-space-2);
}

.kpi-label {
  font-size: var(--yilin-font-sm);
  font-weight: 500;
  color: var(--yilin-text-secondary);
}

.kpi-icon-badge {
  width: 36px;
  height: 36px;
  border-radius: var(--yilin-radius-md);
  display: grid;
  place-items: center;
  flex-shrink: 0;
}

.kpi-icon-badge.primary {
  background-color: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
}

.kpi-icon-badge.success {
  background-color: #ecfdf5;
  color: #059669;
}

.kpi-icon-badge.warn {
  background-color: #fffbeb;
  color: #d97706;
}

.kpi-icon-badge.star {
  background-color: #fefce8;
  color: #ca8a04;
}

.kpi-icon {
  font-size: 18px;
}

.kpi-value {
  margin: var(--yilin-space-3) 0 var(--yilin-space-2);
  font-size: 28px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  color: var(--yilin-text-primary);
  line-height: 1.15;
  transition: opacity 0.25s ease, transform 0.25s ease;
}

.kpi-card.is-refreshing .kpi-value {
  opacity: 0.45;
  transform: translateY(2px);
}

.kpi-unit {
  font-size: var(--yilin-font-base);
  font-weight: 500;
  color: var(--yilin-text-secondary);
  margin-inline-start: var(--yilin-space-1);
}

.kpi-empty-value {
  font-size: var(--yilin-font-xl);
  font-weight: 600;
  color: var(--yilin-text-muted);
}

.kpi-foot {
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.trend-neutral {
  color: var(--yilin-text-secondary);
  font-weight: 500;
}

.charts-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--yilin-space-4);
}

.pending-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--yilin-space-4);
}

.panel-card {
  padding: var(--yilin-space-4) var(--yilin-space-5);
  min-inline-size: 0;
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.04);
}

.panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--yilin-space-2);
  margin-bottom: var(--yilin-space-3);
}

.panel-title {
  margin: 0;
  font-size: var(--yilin-font-lg);
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.panel-sub {
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.pending-title-group {
  display: inline-flex;
  align-items: center;
  gap: var(--yilin-space-2);
}

.pending-title-group :deep(.status-dot) {
  font-size: var(--yilin-font-lg);
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.status-pill {
  padding: 2px var(--yilin-space-2);
  border-radius: 999px;
  font-size: var(--yilin-font-xs);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.pill-review {
  background-color: #fffbeb;
  color: #b45309;
  border: 1px solid #fde68a;
}

.pill-dispatch {
  background-color: #f0f9ff;
  color: #0369a1;
  border: 1px solid #bae6fd;
}

.chart-box {
  width: 100%;
  height: 280px;
}

.chart-empty {
  height: 280px;
  display: grid;
  place-items: center;
}

.muted-text {
  color: var(--yilin-text-muted);
}

:deep(.clickable-row) {
  cursor: pointer;
}

:deep(.clickable-row > td.el-table__cell) {
  transition: background-color 0.15s ease;
}

:deep(.clickable-row:hover > td.el-table__cell) {
  background-color: var(--el-color-primary-light-9) !important;
}

@media (max-width: 1120px) {
  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .charts-grid,
  .pending-grid {
    grid-template-columns: 1fr;
  }
}
</style>
