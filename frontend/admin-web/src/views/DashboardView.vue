<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue';
import * as echarts from 'echarts';
import {
  Key,
  OfficeBuilding,
  Refresh,
  User,
  UserFilled,
} from '@element-plus/icons-vue';
import type { DashboardOverview } from '@shared/index';
import { getDashboardOverviewApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';

const authStore = useAuthStore();

const loading = ref(false);
const overview = ref<DashboardOverview | null>(null);
const chartRef = ref<HTMLDivElement | null>(null);

let chartInstance: echarts.ECharts | null = null;
let resizeObserver: ResizeObserver | null = null;

function renderChart() {
  if (!chartRef.value || !overview.value) return;
  if (!chartInstance) {
    chartInstance = echarts.init(chartRef.value);
  }

  const data = overview.value.roleDistribution.map((item) => ({
    name: item.roleName,
    value: item.count,
  }));

  chartInstance.setOption({
    color: ['#0f766e', '#14b8a6', '#3b82f6', '#f59e0b'],
    tooltip: {
      trigger: 'item',
      formatter: '{b}: {c} 人 ({d}%)',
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
        name: '角色人数分布',
        type: 'pie',
        radius: ['46%', '72%'],
        center: ['50%', '44%'],
        avoidLabelOverlap: true,
        itemStyle: {
          borderRadius: 6,
          borderColor: '#ffffff',
          borderWidth: 2,
        },
        label: {
          show: true,
          formatter: '{b}\n{c}人',
          fontSize: 12,
        },
        data,
      },
    ],
  });
}

async function loadData() {
  loading.value = true;
  try {
    const overviewRes = await getDashboardOverviewApi();
    overview.value = overviewRes.data;
    await nextTick();
    renderChart();
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  loadData();
  if (chartRef.value && typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => {
      chartInstance?.resize();
    });
    resizeObserver.observe(chartRef.value);
  }
});

onBeforeUnmount(() => {
  resizeObserver?.disconnect();
  resizeObserver = null;
  chartInstance?.dispose();
  chartInstance = null;
});
</script>

<template>
  <div v-loading="loading" class="dashboard-page">
    <section class="welcome-bar yilin-card">
      <div>
        <h1 class="welcome-title">
          你好，{{ authStore.user?.realName || authStore.user?.username }}
        </h1>
        <p class="welcome-sub">
          当前所属范围：{{ authStore.user?.communityName || '全平台' }}
        </p>
      </div>
      <div class="welcome-actions">
        <el-button :icon="Refresh" @click="loadData">刷新数据</el-button>
      </div>
    </section>

    <section class="kpi-grid" aria-label="核心运营指标">
      <div class="kpi-card yilin-card">
        <div class="kpi-head">
          <span class="kpi-label">系统用户总数</span>
          <el-icon class="kpi-icon"><User /></el-icon>
        </div>
        <div class="kpi-value">{{ overview?.totalUsers ?? 0 }}</div>
        <div class="kpi-foot">启用账号 {{ overview?.activeUsers ?? 0 }} 个</div>
      </div>

      <div class="kpi-card yilin-card">
        <div class="kpi-head">
          <span class="kpi-label">业务角色数量</span>
          <el-icon class="kpi-icon"><UserFilled /></el-icon>
        </div>
        <div class="kpi-value">{{ overview?.totalRoles ?? 0 }}</div>
        <div class="kpi-foot">按角色与社区范围控制访问</div>
      </div>

      <div class="kpi-card yilin-card">
        <div class="kpi-head">
          <span class="kpi-label">服务社区数量</span>
          <el-icon class="kpi-icon"><OfficeBuilding /></el-icon>
        </div>
        <div class="kpi-value">{{ overview?.totalCommunities ?? 0 }}</div>
        <div class="kpi-foot">覆盖居家养老试点社区</div>
      </div>

      <div class="kpi-card yilin-card">
        <div class="kpi-head">
          <span class="kpi-label">权限配置项</span>
          <el-icon class="kpi-icon"><Key /></el-icon>
        </div>
        <div class="kpi-value">{{ overview?.totalPermissions ?? 0 }}</div>
        <div class="kpi-foot">系统功能权限配置</div>
      </div>
    </section>

    <section class="content-grid">
      <div class="panel-card yilin-card">
        <div class="panel-header">
          <h2 class="panel-title">用户角色分布</h2>
        </div>
        <div ref="chartRef" class="chart-box" />
      </div>

      <div class="panel-card yilin-card">
        <div class="panel-header">
          <h2 class="panel-title">近期操作审计日志</h2>
        </div>
        <el-table :data="overview?.recentLogs ?? []" size="small" stripe style="width: 100%">
          <el-table-column prop="username" label="操作人" width="95" />
          <el-table-column prop="module" label="模块" width="95" />
          <el-table-column prop="action" label="操作内容" min-width="150" show-overflow-tooltip />
          <el-table-column label="状态" width="76" align="center">
            <template #default="{ row }">
              <el-tag :type="row.success === 1 ? 'success' : 'danger'" size="small">
                {{ row.success === 1 ? '成功' : '失败' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="createTime" label="操作时间" width="160" />
        </el-table>
      </div>
    </section>
  </div>
</template>

<style scoped>
.dashboard-page {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.welcome-bar {
  padding: 18px 22px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
}

.welcome-title {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: var(--yilin-text-primary);
}

.welcome-sub {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--yilin-text-secondary);
}

.welcome-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.kpi-card {
  padding: 18px 20px;
}

.kpi-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.kpi-label {
  font-size: 13px;
  color: var(--yilin-text-secondary);
}

.kpi-icon {
  font-size: 18px;
  color: var(--el-color-primary);
}

.kpi-value {
  margin: 10px 0 6px;
  font-size: 28px;
  font-weight: 700;
  color: var(--yilin-text-primary);
  line-height: 1.1;
}

.kpi-foot {
  font-size: 12px;
  color: var(--yilin-text-muted);
}

.content-grid {
  display: grid;
  grid-template-columns: 380px 1fr;
  gap: 16px;
}

.panel-card {
  padding: 18px 20px;
  min-width: 0;
}

.panel-header {
  margin-bottom: 14px;
}

.panel-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.chart-box {
  width: 100%;
  height: 300px;
}

@media (max-width: 1120px) {
  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .content-grid {
    grid-template-columns: 1fr;
  }
}
</style>
