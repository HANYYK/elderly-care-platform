<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import {
  ArrowRight,
  DataAnalysis,
  Document,
  Key,
  OfficeBuilding,
  Refresh,
  UserFilled,
} from '@element-plus/icons-vue';
import {
  formatDateTime,
  RoleLabelMap,
  type CommunityInfo,
  type DashboardOverview,
} from '@shared/index';
import { getDashboardOverviewApi, listCommunitiesApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';
import PageContainer from '@/components/PageContainer.vue';
import StatusDot from '@/components/StatusDot.vue';

const router = useRouter();
const authStore = useAuthStore();

const loading = ref(false);
const overview = ref<DashboardOverview | null>(null);
const boundCommunities = ref<CommunityInfo[]>([]);

const headerDescription = computed(
  () =>
    `你好，${authStore.user?.realName || authStore.user?.username || '区域管理员'} · 区域治理与多社区监管中枢`,
);

const latestLogTimeText = computed(() => {
  const latest = overview.value?.recentLogs?.[0];
  if (!latest?.createTime) {
    return '暂无近期操作记录';
  }
  return `最新：${formatDateTime(latest.createTime)}`;
});

const roleDistributionList = computed(() => {
  const data = overview.value;
  if (!data) return [];
  const baseTotal = Math.max(
    data.totalUsers || 0,
    data.roleDistribution.reduce((sum, item) => sum + item.count, 0),
    1,
  );
  return data.roleDistribution.map((item) => ({
    ...item,
    displayName: item.roleName || RoleLabelMap[item.roleCode] || item.roleCode,
    percent: Math.round((item.count / baseTotal) * 100),
  }));
});

const shortcuts = computed(() => {
  const items = [
    {
      key: 'communities',
      title: '我的社区',
      desc: '查看所绑定社区列表或自主新建社区并纳入管辖',
      path: '/communities',
      icon: OfficeBuilding,
      visible: authStore.isAreaAdmin,
    },
    {
      key: 'users',
      title: '调度员管理',
      desc: '为所绑定社区创建及维护社区调度员账号与状态',
      path: '/system/users',
      icon: UserFilled,
      visible: authStore.hasPermission('system:user:list'),
    },
    {
      key: 'logs',
      title: '操作日志',
      desc: '追溯所绑定社区关键管理操作与业务写操作耗时',
      path: '/system/logs',
      icon: Document,
      visible: authStore.hasPermission('system:log:list'),
    },
  ];
  return items.filter((item) => item.visible);
});

async function loadData() {
  loading.value = true;
  try {
    const [overviewRes, commRes] = await Promise.all([
      getDashboardOverviewApi(),
      listCommunitiesApi(),
    ]);
    overview.value = overviewRes.data;
    boundCommunities.value = commRes.data;
  } catch {
    // 统一由 http 拦截器提示
  } finally {
    loading.value = false;
  }
}

function enterCommunityDashboard(communityId: number) {
  router.push({ path: '/dashboard', query: { communityId: String(communityId) } });
}

onMounted(() => {
  loadData();
});
</script>

<template>
  <PageContainer title="区域概览" :description="headerDescription">
    <template #actions>
      <el-button
        v-permission="'dashboard:view'"
        :icon="DataAnalysis"
        @click="router.push('/dashboard')"
      >
        区域运营看板
      </el-button>
      <el-button :icon="Refresh" :loading="loading" @click="loadData">刷新数据</el-button>
    </template>

    <el-skeleton :loading="loading && !overview" animated>
      <template #template>
        <div class="kpi-grid skeleton-gap">
          <div v-for="i in 4" :key="i" class="kpi-card yilin-card">
            <el-skeleton-item variant="text" style="width: 48%; margin-bottom: 14px" />
            <el-skeleton-item variant="h1" style="width: 36%; height: 28px; margin-bottom: 10px" />
            <el-skeleton-item variant="text" style="width: 65%" />
          </div>
        </div>
        <div class="overview-main-grid skeleton-gap">
          <div class="panel-card yilin-card">
            <el-skeleton-item variant="text" style="width: 40%; margin-bottom: 16px" />
            <el-skeleton-item variant="rect" style="width: 100%; height: 240px" />
          </div>
          <div class="panel-card yilin-card">
            <el-skeleton-item variant="text" style="width: 40%; margin-bottom: 16px" />
            <el-skeleton-item variant="rect" style="width: 100%; height: 240px" />
          </div>
        </div>
      </template>

      <template #default>
        <section class="kpi-grid" aria-label="区域治理指标">
          <div class="kpi-card yilin-card" :class="{ 'is-refreshing': loading }">
            <div class="kpi-head">
              <span class="kpi-label">绑定社区数</span>
              <span class="kpi-icon-badge admin-blue">
                <el-icon class="kpi-icon"><OfficeBuilding /></el-icon>
              </span>
            </div>
            <div class="kpi-value">{{ boundCommunities.length }}</div>
            <div class="kpi-foot">当前区域管理员管辖社区范围</div>
          </div>

          <div class="kpi-card yilin-card" :class="{ 'is-refreshing': loading }">
            <div class="kpi-head">
              <span class="kpi-label">区域用户总数</span>
              <span class="kpi-icon-badge admin-indigo">
                <el-icon class="kpi-icon"><UserFilled /></el-icon>
              </span>
            </div>
            <div class="kpi-value">{{ overview?.totalUsers ?? 0 }}</div>
            <div class="kpi-foot">当前启用账号 {{ overview?.activeUsers ?? 0 }} 人</div>
          </div>

          <div class="kpi-card yilin-card" :class="{ 'is-refreshing': loading }">
            <div class="kpi-head">
              <span class="kpi-label">系统角色数</span>
              <span class="kpi-icon-badge admin-slate">
                <el-icon class="kpi-icon"><Key /></el-icon>
              </span>
            </div>
            <div class="kpi-value">{{ overview?.totalRoles ?? 0 }}</div>
            <div class="kpi-foot">累计权限字典 {{ overview?.totalPermissions ?? 0 }} 项</div>
          </div>

          <div class="kpi-card yilin-card" :class="{ 'is-refreshing': loading }">
            <div class="kpi-head">
              <span class="kpi-label">近期审计日志</span>
              <span class="kpi-icon-badge admin-teal">
                <el-icon class="kpi-icon"><Document /></el-icon>
              </span>
            </div>
            <div class="kpi-value">{{ overview?.recentLogs.length ?? 0 }}</div>
            <div class="kpi-foot">{{ latestLogTimeText }}</div>
          </div>
        </section>

        <section class="panel-card yilin-card" aria-label="我绑定的社区">
          <div class="panel-header">
            <div>
              <h2 class="panel-title">我管理的社区（{{ boundCommunities.length }} 个）</h2>
              <span class="panel-sub">展示当前区域管理员名下绑定的服务社区，可一键进入单社区运营看板</span>
            </div>
            <el-button link type="primary" @click="router.push('/communities')">
              管理我的社区
              <el-icon class="el-icon--right"><ArrowRight /></el-icon>
            </el-button>
          </div>

          <div v-if="boundCommunities.length > 0" class="community-card-grid">
            <div v-for="item in boundCommunities" :key="item.id" class="community-card">
              <div class="community-card-head">
                <div>
                  <div class="community-card-name">{{ item.communityName }}</div>
                  <div class="mono-code community-card-code">{{ item.communityCode }}</div>
                </div>
                <StatusDot
                  :label="item.status === 1 ? '启用中' : '已停用'"
                  :tone="item.status === 1 ? 'success' : 'info'"
                />
              </div>
              <div class="community-card-meta">
                <span>负责人：{{ item.contactName || '-' }}</span>
                <span v-if="item.address">{{ item.address }}</span>
              </div>
              <div class="community-card-foot">
                <el-button
                  type="primary"
                  plain
                  size="small"
                  :icon="DataAnalysis"
                  @click="enterCommunityDashboard(item.id)"
                >
                  进入看板
                </el-button>
              </div>
            </div>
          </div>

          <el-empty v-else description="请先在『我的社区』中创建社区" :image-size="68">
            <el-button type="primary" @click="router.push('/communities')">前往我的社区</el-button>
          </el-empty>
        </section>

        <section v-if="shortcuts.length > 0" class="shortcut-grid" aria-label="区域治理快捷入口">
          <button
            v-for="item in shortcuts"
            :key="item.key"
            type="button"
            class="shortcut-card yilin-card"
            @click="router.push(item.path)"
          >
            <div class="shortcut-icon-wrap">
              <el-icon :size="20"><component :is="item.icon" /></el-icon>
            </div>
            <div class="shortcut-body">
              <div class="shortcut-title-row">
                <span class="shortcut-title">{{ item.title }}</span>
                <el-icon class="shortcut-arrow"><ArrowRight /></el-icon>
              </div>
              <p class="shortcut-desc">{{ item.desc }}</p>
            </div>
          </button>
        </section>

        <section class="overview-main-grid" aria-label="角色分布与最近审计日志">
          <div class="panel-card yilin-card">
            <div class="panel-header">
              <div>
                <h2 class="panel-title">区域角色分布</h2>
                <span class="panel-sub">按角色统计绑定社区内账号数量</span>
              </div>
            </div>

            <div v-if="roleDistributionList.length > 0" class="role-dist-list">
              <div v-for="item in roleDistributionList" :key="item.roleCode" class="role-dist-item">
                <div class="role-dist-top">
                  <div class="role-dist-name-group">
                    <span class="role-dist-name">{{ item.displayName }}</span>
                    <span class="mono-code">{{ item.roleCode }}</span>
                  </div>
                  <span class="role-dist-count num-tabular">{{ item.count }} 人</span>
                </div>
                <el-progress
                  :percentage="item.percent"
                  :stroke-width="8"
                  :show-text="false"
                  color="#1d4ed8"
                />
              </div>
            </div>
            <el-empty v-else description="暂无角色分布数据" :image-size="64" />
          </div>

          <div class="panel-card yilin-card">
            <div class="panel-header">
              <div>
                <h2 class="panel-title">最近操作日志</h2>
                <span class="panel-sub">展示绑定社区内近期关键管理与业务写操作</span>
              </div>
              <el-button
                v-if="authStore.hasPermission('system:log:list')"
                link
                type="primary"
                @click="router.push('/system/logs')"
              >
                查看全部日志
                <el-icon class="el-icon--right"><ArrowRight /></el-icon>
              </el-button>
            </div>

            <el-table
              v-if="(overview?.recentLogs?.length ?? 0) > 0"
              :data="overview?.recentLogs ?? []"
              size="small"
              stripe
              style="width: 100%"
            >
              <el-table-column prop="username" label="操作账号" min-width="96" show-overflow-tooltip>
                <template #default="{ row }">
                  <span class="mono-code">{{ row.username || '-' }}</span>
                </template>
              </el-table-column>
              <el-table-column prop="module" label="功能模块" min-width="100" show-overflow-tooltip />
              <el-table-column prop="action" label="动作" min-width="105" show-overflow-tooltip />
              <el-table-column label="结果" width="76">
                <template #default="{ row }">
                  <StatusDot
                    :label="row.success === 1 ? '成功' : '失败'"
                    :tone="row.success === 1 ? 'success' : 'danger'"
                  />
                </template>
              </el-table-column>
              <el-table-column label="耗时" width="76" align="right">
                <template #default="{ row }">
                  <span class="num-tabular">{{ row.costMs }} ms</span>
                </template>
              </el-table-column>
              <el-table-column label="操作时间" min-width="148" show-overflow-tooltip>
                <template #default="{ row }">
                  <span class="num-tabular">{{ formatDateTime(row.createTime) }}</span>
                </template>
              </el-table-column>
            </el-table>
            <el-empty v-else description="暂无近期操作日志" :image-size="64" />
          </div>
        </section>
      </template>
    </el-skeleton>
  </PageContainer>
</template>

<style scoped>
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
  transition: box-shadow 0.2s ease, border-color 0.2s ease;
}

.kpi-card:hover {
  border-color: #93c5fd;
  box-shadow: 0 6px 16px rgba(30, 64, 175, 0.08);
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

.kpi-icon-badge.admin-blue {
  background-color: #eff6ff;
  color: #1d4ed8;
}

.kpi-icon-badge.admin-indigo {
  background-color: #eef2ff;
  color: #4338ca;
}

.kpi-icon-badge.admin-slate {
  background-color: #f1f5f9;
  color: #334155;
}

.kpi-icon-badge.admin-teal {
  background-color: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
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
  transition: opacity 0.2s ease;
}

.kpi-card.is-refreshing .kpi-value {
  opacity: 0.45;
}

.kpi-foot {
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.shortcut-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--yilin-space-4);
}

.shortcut-card {
  width: 100%;
  padding: var(--yilin-space-4);
  display: flex;
  align-items: flex-start;
  gap: var(--yilin-space-3);
  text-align: left;
  cursor: pointer;
  transition: border-color 0.2s ease, box-shadow 0.2s ease, transform 0.2s ease;
}

.shortcut-card:hover {
  border-color: #60a5fa;
  box-shadow: 0 6px 16px rgba(30, 64, 175, 0.08);
  transform: translateY(-1px);
}

.shortcut-icon-wrap {
  width: 40px;
  height: 40px;
  border-radius: 10px;
  background-color: #eff6ff;
  color: #1d4ed8;
  display: grid;
  place-items: center;
  flex-shrink: 0;
}

.shortcut-body {
  min-width: 0;
  flex: 1;
}

.shortcut-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.shortcut-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.shortcut-arrow {
  color: #1d4ed8;
  font-size: 14px;
}

.shortcut-desc {
  margin: 4px 0 0;
  font-size: var(--yilin-font-xs);
  line-height: 1.5;
  color: var(--yilin-text-secondary);
}

.overview-main-grid {
  display: grid;
  grid-template-columns: minmax(300px, 0.85fr) minmax(0, 1.45fr);
  gap: var(--yilin-space-4);
  align-items: start;
}

.panel-card {
  padding: var(--yilin-space-4) var(--yilin-space-5);
  min-inline-size: 0;
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.04);
}

.panel-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--yilin-space-2);
  margin-bottom: var(--yilin-space-4);
}

.panel-title {
  margin: 0;
  font-size: var(--yilin-font-lg);
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.panel-sub {
  display: block;
  margin-top: 2px;
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.role-dist-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.role-dist-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.role-dist-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.role-dist-name-group {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.role-dist-name {
  font-size: var(--yilin-font-sm);
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.role-dist-count {
  font-size: var(--yilin-font-sm);
  font-weight: 600;
  color: var(--yilin-text-secondary);
}

@media (max-width: 1120px) {
  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .shortcut-grid,
  .overview-main-grid,
  .community-card-grid {
    grid-template-columns: 1fr;
  }
}

.community-card-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--yilin-space-3);
}

.community-card {
  padding: 14px 16px;
  border: 1px solid var(--yilin-border);
  border-radius: var(--yilin-radius-md);
  background-color: #f8fafc;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 10px;
}

.community-card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.community-card-name {
  font-size: var(--yilin-font-base);
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.community-card-code {
  margin-top: 2px;
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.community-card-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-secondary);
}

.community-card-foot {
  display: flex;
  justify-content: flex-end;
}
</style>
