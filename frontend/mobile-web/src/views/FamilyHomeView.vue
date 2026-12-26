<script setup lang="ts">
import CarePanel from '@/components/CarePanel.vue';
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import {
  FamilyRelationTypeLabelMap,
  RoleLabelMap,
  formatDateTime,
  type FamilyRelationVO,
} from '@shared/index';
import { listMyFamilyBindingsApi } from '@/api/familyBinding';
import { getUnreadCountApi, pageNotificationsApi } from '@/api/notification';
import { http } from '@/api/http';
import { useMobileAuthStore } from '@/stores/auth';
import { useMobileNotificationStore } from '@/stores/notification';

interface ElderOverviewCard {
  elderId: number;
  elderName: string;
  relationLabel: string;
  communityName: string;
  isPrimary: boolean;
  inProgressCount: number;
  pendingConfirmCount: number;
  completedCount: number;
  latestNotifyTime: string | null;
}

const expandedId = ref<number>();
const careRefreshKey = ref(0);
const router = useRouter();
const authStore = useMobileAuthStore();

const loading = ref(false);
const overviewFailed = ref(false);
const refreshing = ref(false);
const bindings = ref<FamilyRelationVO[]>([]);
const summary = ref<{elderId:number;activeCount:number;confirmCount:number;completedCount:number;lastActivity:string}[]>([]);
const notificationStore = useMobileNotificationStore();
const unreadCount = computed(() => notificationStore.unreadCount);

const user = computed(() => authStore.user);
const roleLabel = computed(() => RoleLabelMap.FAMILY ?? '家属用户');

const approvedBindings = computed(() =>
  bindings.value.filter((item) => item.bindStatus === 'APPROVED'),
);
const pendingBindingCount = computed(
  () => bindings.value.filter((item) => item.bindStatus === 'PENDING').length,
);

const urgentCount = ref(0);
const urgentFailed = ref(false);
const hasUrgentUnread = computed(() => urgentCount.value > 0);

const elderCards = computed<ElderOverviewCard[]>(() => {
  return approvedBindings.value.map((bind) => {
    const stats=summary.value.find(s=>s.elderId===bind.elderId)
    const inProgressCount=Number(stats?.activeCount??0);
    const pendingConfirmCount=Number(stats?.confirmCount??0);
    const completedCount=Number(stats?.completedCount??0);
    return {
      elderId: bind.elderId,
      elderName: bind.elderName,
      relationLabel: FamilyRelationTypeLabelMap[bind.relationType] ?? bind.relationType,
      communityName: bind.communityName || '所属社区',
      isPrimary: bind.isPrimary === 1,
      inProgressCount,
      pendingConfirmCount,
      completedCount,
      latestNotifyTime: stats?.lastActivity ? formatDateTime(stats.lastActivity, false) : null,
    };
  }).sort((a,b)=>b.pendingConfirmCount-a.pendingConfirmCount || b.inProgressCount-a.inProgressCount);
});

async function loadAlerts() {
  const [unread, urgent] = await Promise.all([
    getUnreadCountApi().catch(() => null),
    pageNotificationsApi({ pageNum: 1, pageSize: 1, notifyType: 'EMERGENCY', isRead: 0 }).catch(() => null),
  ]);
  urgentFailed.value = !urgent;
  urgentCount.value = urgent?.data.total ?? 0;
  if (unread) notificationStore.setUnreadCount(Number(unread.data));
}

async function loadFamilyOverview(silent = false) {
  if (!silent) {
    loading.value = true;
  }
  overviewFailed.value = false;
  try {
    const [bindRes, orderRes] = await Promise.all([
      listMyFamilyBindingsApi(),
      http.get<typeof summary.value>('/orders/family-summary'),
    ]);
    bindings.value = bindRes.data ?? [];
    summary.value = orderRes.data ?? [];
  } catch {
    overviewFailed.value = true;
  } finally {
    loading.value = false;
    refreshing.value = false;
  }
}

async function handlePullRefresh() {
  careRefreshKey.value++;
  await Promise.all([loadAlerts(), loadFamilyOverview(true)]);
}

function goBookingForElder(elderId: number) {
  router.push({ path: '/booking', query: { elderId: String(elderId) } });
}

function goOrdersForElder(elderId: number) {
  router.push({ path: '/orders', query: { elderId: String(elderId) } });
}

onMounted(() => {
  void loadAlerts();
  void loadFamilyOverview();
});
</script>

<template>
  <van-pull-refresh v-model="refreshing" @refresh="handlePullRefresh">
    <div class="family-home-page">
    <section class="elder-card family-greeting">
      <div class="greeting-top">
        <div class="greeting-user">
          <div class="greeting-avatar" aria-hidden="true">
            {{ (user?.realName || user?.username || '家').slice(0, 1) }}
          </div>
          <div class="greeting-meta">
            <p class="greeting-hi">您好，{{ user?.realName || user?.username }}</p>
          </div>
        </div>
        <span class="role-badge">{{ roleLabel }}</span>
      </div>
    </section>

    <button
      v-if="unreadCount > 0 || hasUrgentUnread || urgentFailed"
      type="button"
      class="unread-strip touch-target"
      :class="{ 'is-urgent': hasUrgentUnread }"
      @click="router.push('/notifications')"
    >
      <span class="strip-left">
        <van-icon :name="hasUrgentUnread ? 'warning-o' : 'bell-o'" size="20" aria-hidden="true" />
        <span class="strip-text">
          {{
            urgentFailed
              ? '未能核实紧急消息，点击查看消息中心'
              : hasUrgentUnread
                ? `紧急未读 ${urgentCount} 条，共 ${Math.max(unreadCount, urgentCount)} 条未读，请及时查看`
                : `${unreadCount} 条未读消息`
          }}
        </span>
      </span>
      <van-icon name="arrow" size="18" aria-hidden="true" />
    </button>

    <section class="overview-section">
      <div class="section-head">
        <h2 class="elder-section-heading">家人照护总览</h2>
        <button
          v-if="elderCards.length > 0"
          type="button"
          class="manage-link touch-target"
          @click="router.push('/family')"
        >
          管理绑定
        </button>
      </div>

      <van-skeleton title :row="4" :loading="loading">
        <van-button v-if="overviewFailed" block plain @click="loadFamilyOverview()">照护总览加载失败，点击重试</van-button>
        <div v-else-if="elderCards.length === 0" class="elder-card empty-bind-card">
          <van-empty description="还没有绑定家人">
            <template #image>
              <svg viewBox="0 0 120 100" width="88" height="74" fill="none" aria-hidden="true">
                <circle cx="60" cy="50" r="38" fill="#e7f1f0" />
                <circle cx="52" cy="43" r="9" fill="#ffffff" stroke="#0f766e" stroke-width="2.5" />
                <path
                  d="M36 68C36 59 43 53 52 53C61 53 68 59 68 68"
                  stroke="#0f766e"
                  stroke-width="2.5"
                  stroke-linecap="round"
                />
                <circle cx="76" cy="46" r="7" fill="#ffffff" stroke="#0f766e" stroke-width="2.5" />
                <path
                  d="M68 66C69 60 72 56 77 56C82 56 86 60 87 66"
                  stroke="#0f766e"
                  stroke-width="2.5"
                  stroke-linecap="round"
                />
              </svg>
            </template>
          </van-empty>
          <p class="empty-bind-desc">
            {{
              pendingBindingCount > 0
                ? `有 ${pendingBindingCount} 条绑定申请待审核`
                : '绑定家人后可代为预约'
            }}
          </p>
          <van-button type="primary" size="large" block round @click="router.push('/family')">
            {{ pendingBindingCount > 0 ? '查看申请' : '去绑定' }}
          </van-button>
        </div>

        <div v-else class="family-elder-grid">
          <article
            v-for="card in elderCards"
            :key="card.elderId"
            class="elder-card family-elder-card"
          >
            <div class="elder-card-head">
              <div class="elder-person">
                <div class="elder-avatar" aria-hidden="true">
                  {{ card.elderName.slice(0, 1) }}
                </div>
                <div class="elder-identity">
                  <div class="elder-name-line">
                    <h3 class="elder-name">{{ card.elderName }}</h3>
                    <van-tag type="primary" plain size="medium">我是TA的{{ card.relationLabel }}</van-tag>
                    <van-tag v-if="card.isPrimary" type="success" plain size="medium">主联系人</van-tag>
                  </div>
                  <p class="elder-community">{{ card.communityName }}</p>
                </div>
              </div>
            </div>

            <div class="status-metrics">
              <div class="metric-pill is-active">
                <span class="metric-num">{{ card.inProgressCount }}</span>
                <span class="metric-label">进行中</span>
              </div>
              <div class="metric-pill is-confirm">
                <span class="metric-num">{{ card.pendingConfirmCount }}</span>
                <span class="metric-label">待确认</span>
              </div>
              <div class="metric-pill is-done">
                <span class="metric-num">{{ card.completedCount }}</span>
                <span class="metric-label">已完成</span>
              </div>
            </div>

            <p v-if="card.latestNotifyTime" class="latest-notify">
              订单更新：{{ card.latestNotifyTime }}
            </p>

            <div class="elder-card-actions">
              <van-button
                type="primary"
                block
                round
                class="card-action-btn"
                @click="goBookingForElder(card.elderId)"
              >
                为 TA 预约
              </van-button>
              <van-button
                type="primary"
                plain
                block
                round
                class="card-action-btn"
                @click="goOrdersForElder(card.elderId)"
              >
                看记录
              </van-button>
            </div>
            <van-button
              block
              plain
              round
              type="primary"
              style="margin-top: 8px"
              @click="expandedId = expandedId === card.elderId ? undefined : card.elderId"
            >
              {{ expandedId === card.elderId ? '收起动态' : '查看照护动态与推荐服务' }}
            </van-button>
            <CarePanel
              v-if="expandedId === card.elderId"
              :key="`${card.elderId}-${careRefreshKey}`"
              :elder-id="card.elderId"
            />
          </article>
        </div>
      </van-skeleton>
    </section>
    </div>
  </van-pull-refresh>
</template>

<style scoped>
.family-home-page {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.family-greeting {
  border-left: 4px solid var(--elder-brand);
  background: linear-gradient(180deg, #ffffff 0%, #f7fcfa 100%);
}

.greeting-top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem 0.75rem;
}

.greeting-user {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  min-width: 0;
}

.greeting-avatar {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: var(--elder-brand-soft);
  color: var(--elder-brand-text);
  font-size: var(--elder-scale-title);
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.greeting-meta {
  min-width: 0;
}

.greeting-hi {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.greeting-sub {
  margin: 0.15rem 0 0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.role-badge {
  color: var(--elder-brand-text);
  font-size: var(--elder-scale-small);
  font-weight: 600;
  flex-shrink: 0;
}

.unread-strip {
  width: 100%;
  padding: 0.65rem 0.9rem;
  border-radius: 12px;
  border: 1px solid #bae6fd;
  background: var(--family-status-active-soft, #e0f2fe);
  color: var(--family-status-active, #0369a1);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  text-align: left;
  font-size: var(--elder-scale-small);
  font-weight: 600;
  cursor: pointer;
}

.unread-strip.is-urgent {
  border-color: #fecaca;
  background: var(--family-status-urgent-soft, #fee2e2);
  color: var(--family-status-urgent, #b91c1c);
}

.strip-left {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  min-width: 0;
}

.strip-text {
  line-height: 1.4;
}

.overview-section {
  display: flex;
  flex-direction: column;
  gap: 0.7rem;
}

.section-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem 0.75rem;
}

.manage-link {
  border: none;
  background: transparent;
  padding: 0.2rem 0.4rem;
  color: var(--elder-brand-text);
  font-size: var(--elder-scale-small);
  font-weight: 600;
  white-space: nowrap;
  cursor: pointer;
}

.empty-bind-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.75rem;
  text-align: center;
  padding: 1.25rem 1rem 1.5rem;
}

.empty-bind-desc {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
}

.family-elder-card {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.elder-card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.6rem;
}

.elder-person {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  min-width: 0;
}

.elder-avatar {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  background: var(--elder-hero-gradient);
  color: #ffffff;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.elder-identity {
  min-width: 0;
}

.elder-name-line {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.35rem;
}

.elder-name {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.elder-community {
  margin: 0.15rem 0 0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.status-metrics {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0.5rem;
}

.metric-pill {
  padding: 0.5rem 0.4rem;
  border-radius: 10px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.1rem;
}

.metric-pill.is-active {
  background: var(--family-status-active-soft, #e0f2fe);
  color: var(--family-status-active, #0369a1);
}

.metric-pill.is-confirm {
  background: var(--family-status-confirm-soft, #fef3c7);
  color: var(--family-status-confirm, #b45309);
}

.metric-pill.is-done {
  background: var(--family-status-done-soft, #dcfce7);
  color: var(--family-status-done, #15803d);
}

.metric-num {
  font-size: var(--elder-scale-title);
  font-weight: 800;
  line-height: 1.2;
}

.metric-label {
  font-size: var(--elder-scale-small);
  font-weight: 600;
}

.latest-notify {
  margin: 0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.elder-card-actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.6rem;
}

.card-action-btn {
  font-size: var(--elder-scale-body);
  font-weight: 600;
}
</style>
