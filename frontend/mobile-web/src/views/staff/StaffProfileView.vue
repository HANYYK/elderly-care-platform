<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { showConfirmDialog, showSuccessToast } from 'vant';
import {
  OrderStatus,
  RoleLabelMap,
  StaffServiceStatusLabelMap,
  type OrderVO,
  type StaffVO,
} from '@shared/index';
import { pageOrdersApi } from '@/api/order';
import { pageStaffApi } from '@/api/staff';
import { useMobileAuthStore } from '@/stores/auth';

const router = useRouter();
const authStore = useMobileAuthStore();

const loading = ref(false);
const staffProfile = ref<StaffVO | null>(null);
const monthCompletedCount = ref(0);

const user = computed(() => authStore.user);
const displayName = computed(
  () => staffProfile.value?.staffName || user.value?.realName || user.value?.username || '社区服务人员',
);
const ratingText = computed(() => {
  if (staffProfile.value?.avgRating !== null && staffProfile.value?.avgRating !== undefined) {
    return `${Number(staffProfile.value.avgRating).toFixed(2)} 分`;
  }
  return '暂无评分';
});

function getCurrentMonthBounds(): { dateFrom: string; dateTo: string } {
  const now = new Date();
  const year = now.getFullYear();
  const month = now.getMonth() + 1;
  const lastDay = new Date(year, month, 0).getDate();
  const mm = String(month).padStart(2, '0');
  return {
    dateFrom: `${year}-${mm}-01`,
    dateTo: `${year}-${mm}-${String(lastDay).padStart(2, '0')}`,
  };
}

async function loadProfile() {
  loading.value = true;
  try {
    const { dateFrom, dateTo } = getCurrentMonthBounds();
    const [staffRes, completedRes, evaluatedRes] = await Promise.all([
      pageStaffApi({ pageNum: 1, pageSize: 100 }),
      pageOrdersApi({
        pageNum: 1,
        pageSize: 100,
        orderStatus: OrderStatus.COMPLETED,
        assignedToMe: true,
        dateFrom,
        dateTo,
      }),
      pageOrdersApi({
        pageNum: 1,
        pageSize: 100,
        orderStatus: OrderStatus.EVALUATED,
        assignedToMe: true,
        dateFrom,
        dateTo,
      }),
    ]);

    const currentUserId = authStore.user?.id;
    staffProfile.value =
      staffRes.data.records.find((s) => s.userId === currentUserId) ?? null;

    const uniqueIds = new Set<number>();
    const merged: OrderVO[] = [...completedRes.data.records, ...evaluatedRes.data.records];
    for (const item of merged) {
      uniqueIds.add(item.id);
    }
    monthCompletedCount.value = uniqueIds.size;
  } finally {
    loading.value = false;
  }
}

async function handleLogout() {
  try {
    await showConfirmDialog({
      title: '退出登录',
      message: '确定要退出当前服务人员账号吗？',
      confirmButtonText: '确认退出',
      cancelButtonText: '取消',
    });
  } catch {
    return;
  }
  await authStore.logout();
  showSuccessToast('已退出登录');
  await router.replace('/login');
}

onMounted(loadProfile);
</script>

<template>
  <div class="staff-profile-page">
    <van-skeleton title :row="5" :loading="loading">
      <section class="hero-card">
        <div class="hero-top">
          <div>
            <h2 class="staff-name">{{ displayName }}</h2>
            <p class="staff-community">{{ user?.communityName || staffProfile?.communityName || '社区服务驿站' }}</p>
          </div>
          <van-tag type="success" size="medium">
            {{
              staffProfile
                ? StaffServiceStatusLabelMap[staffProfile.serviceStatus] ?? staffProfile.serviceStatus
                : RoleLabelMap.STAFF
            }}
          </van-tag>
        </div>

        <div class="kpi-strip">
          <div class="kpi-cell">
            <span class="kpi-value">{{ ratingText }}</span>
            <span class="kpi-label">服务评分</span>
          </div>
          <div class="kpi-divider" />
          <div class="kpi-cell">
            <span class="kpi-value">{{ monthCompletedCount }} 单</span>
            <span class="kpi-label">本月完成单量</span>
          </div>
        </div>
      </section>

      <section class="elder-card info-card">
        <h3 class="card-heading">工作档案信息</h3>
        <div class="kv-row">
          <span class="kv-key">姓名</span>
          <span class="kv-val strong">{{ displayName }}</span>
        </div>
        <div class="kv-row">
          <span class="kv-key">工号</span>
          <span class="kv-val">{{ staffProfile?.staffCode || '未绑定护理工号' }}</span>
        </div>
        <div class="kv-row">
          <span class="kv-key">岗位</span>
          <span class="kv-val">{{ staffProfile?.jobTitle || '社区工作人员' }}</span>
        </div>
        <div class="kv-row">
          <span class="kv-key">联系电话</span>
          <span class="kv-val">{{ staffProfile?.phone || user?.phone || '-' }}</span>
        </div>
        <div class="kv-row">
          <span class="kv-key">登录账号</span>
          <span class="kv-val">{{ user?.username || '-' }}</span>
        </div>
        <div v-if="staffProfile?.skills?.length" class="skills-block">
          <span class="kv-key">持有技能</span>
          <div class="skill-tags">
            <van-tag
              v-for="skill in staffProfile.skills"
              :key="skill.skillId"
              type="primary"
              plain
              size="medium"
            >
              {{ skill.skillName }}
            </van-tag>
          </div>
        </div>
      </section>

      <van-button type="danger" plain size="large" block round @click="handleLogout">
        退出登录
      </van-button>
    </van-skeleton>
  </div>
</template>

<style scoped>
.staff-profile-page {
  display: flex;
  flex-direction: column;
  gap: 0.95rem;
}

.hero-card {
  padding: 1.25rem;
  border-radius: 16px;
  background: linear-gradient(145deg, #0f766e 0%, #115e59 100%);
  color: #ffffff;
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.hero-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.75rem;
}

.staff-name {
  margin: 0;
  font-size: var(--elder-scale-hero);
  font-weight: 700;
}

.staff-community {
  margin: 0.25rem 0 0;
  font-size: var(--elder-scale-body);
  color: rgba(255, 255, 255, 0.9);
}

.kpi-strip {
  display: flex;
  align-items: center;
  justify-content: space-around;
  padding-top: 0.85rem;
  border-top: 1px solid rgba(255, 255, 255, 0.2);
}

.kpi-cell {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.2rem;
}

.kpi-value {
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.kpi-label {
  font-size: 0.85rem;
  color: rgba(255, 255, 255, 0.86);
}

.kpi-divider {
  width: 1px;
  height: 28px;
  background: rgba(255, 255, 255, 0.25);
}

.info-card {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
}

.card-heading {
  margin: 0 0 0.2rem;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.kv-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  font-size: var(--elder-scale-body);
}

.kv-key {
  color: var(--elder-text-secondary);
  flex-shrink: 0;
}

.kv-val {
  color: var(--elder-text-primary);
  text-align: right;
}

.kv-val.strong {
  font-weight: 700;
}

.skills-block {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  padding-top: 0.35rem;
  border-top: 1px dashed var(--elder-border);
}

.skill-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem;
}
</style>
