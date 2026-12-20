<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import {
  FamilyRelationTypeLabelMap,
  RoleLabelMap,
  formatDateTime,
  type FamilyRelationVO,
  type NotificationVO,
  type OrderVO,
} from '@shared/index';
import { listMyFamilyBindingsApi } from '@/api/familyBinding';
import { getUnreadCountApi, pageNotificationsApi } from '@/api/notification';
import { pageOrdersApi } from '@/api/order';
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

const IN_PROGRESS_STATUSES = new Set([
  'PENDING_REVIEW',
  'PENDING_DISPATCH',
  'DISPATCHED',
  'ACCEPTED',
  'IN_SERVICE',
]);
const COMPLETED_STATUSES = new Set(['COMPLETED', 'EVALUATED']);

const router = useRouter();
const authStore = useMobileAuthStore();

const loading = ref(false);
const bindings = ref<FamilyRelationVO[]>([]);
const orders = ref<OrderVO[]>([]);
const notifications = ref<NotificationVO[]>([]);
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

const hasUrgentUnread = computed(() =>
  notifications.value.some((n) => n.isRead === 0 && n.notifyType === 'EMERGENCY'),
);

const elderCards = computed<ElderOverviewCard[]>(() => {
  const orderElderMap = new Map<number, number>();
  for (const order of orders.value) {
    orderElderMap.set(order.id, order.elderId);
  }

  return approvedBindings.value.map((bind) => {
    const elderOrders = orders.value.filter((o) => o.elderId === bind.elderId);
    const inProgressCount = elderOrders.filter((o) =>
      IN_PROGRESS_STATUSES.has(o.orderStatus),
    ).length;
    const pendingConfirmCount = elderOrders.filter(
      (o) => o.orderStatus === 'PENDING_CONFIRM',
    ).length;
    const completedCount = elderOrders.filter((o) =>
      COMPLETED_STATUSES.has(o.orderStatus),
    ).length;

    const latestNotify = notifications.value.find((n) => {
      if (n.bizId && orderElderMap.get(n.bizId) === bind.elderId) {
        return true;
      }
      return Boolean(bind.elderName && n.content?.includes(bind.elderName));
    });

    return {
      elderId: bind.elderId,
      elderName: bind.elderName,
      relationLabel: FamilyRelationTypeLabelMap[bind.relationType] ?? bind.relationType,
      communityName: bind.communityName || '所属社区',
      isPrimary: bind.isPrimary === 1,
      inProgressCount,
      pendingConfirmCount,
      completedCount,
      latestNotifyTime: latestNotify ? formatDateTime(latestNotify.createTime, false) : null,
    };
  });
});

async function loadFamilyOverview() {
  loading.value = true;
  try {
    const [bindRes, orderRes, unreadRes, notifyRes] = await Promise.all([
      listMyFamilyBindingsApi(),
      pageOrdersApi({ pageNum: 1, pageSize: 100 }),
      getUnreadCountApi().catch(() => ({ data: 0 })),
      pageNotificationsApi({ pageNum: 1, pageSize: 20 }).catch(() => ({
        data: { records: [] as NotificationVO[] },
      })),
    ]);
    bindings.value = bindRes.data ?? [];
    orders.value = orderRes.data?.records ?? [];
    notificationStore.setUnreadCount(Number(unreadRes.data ?? 0));
    notifications.value = notifyRes.data?.records ?? [];
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
  }
}

function goBookingForElder(elderId: number) {
  router.push({ path: '/booking', query: { elderId: String(elderId) } });
}

function goOrdersForElder(elderId: number) {
  router.push({ path: '/orders', query: { elderId: String(elderId) } });
}

onMounted(loadFamilyOverview);
</script>

<template>
  <div class="family-home-page">
    <section class="elder-card family-greeting">
      <div class="greeting-top">
        <div class="greeting-user">
          <div class="greeting-avatar" aria-hidden="true">
            {{ (user?.realName || user?.username || '家').slice(0, 1) }}
          </div>
          <div class="greeting-meta">
            <p class="greeting-hi">您好，{{ user?.realName || user?.username }}</p>
            <p class="greeting-sub">随时看看家人今天的情况</p>
          </div>
        </div>
        <span class="role-badge">{{ roleLabel }}</span>
      </div>
    </section>

    <button
      v-if="unreadCount > 0"
      type="button"
      class="unread-strip touch-target"
      :class="{ 'is-urgent': hasUrgentUnread }"
      @click="router.push('/notifications')"
    >
      <span class="strip-left">
        <van-icon :name="hasUrgentUnread ? 'warning-o' : 'bell-o'" size="20" aria-hidden="true" />
        <span class="strip-text">
          {{
            hasUrgentUnread
              ? `有紧急/重要未读提醒（${unreadCount} 条），请及时查看`
              : `有 ${unreadCount} 条未读服务动态，点击查看`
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
        <div v-if="elderCards.length === 0" class="elder-card empty-bind-card">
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
                ? `您有 ${pendingBindingCount} 条绑定申请正在等待社区审核，审核通过后即可查看家人动态并代为预约。`
                : '绑定家中老人档案并通过社区审核后，即可在这里查看服务状态并代为预约。'
            }}
          </p>
          <van-button type="primary" size="large" block round @click="router.push('/family')">
            去绑定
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
              最近通知：{{ card.latestNotifyTime }}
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
          </article>
        </div>
      </van-skeleton>
    </section>
  </div>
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
  padding: 0.2rem 0.65rem;
  border-radius: 999px;
  background: var(--elder-brand-soft);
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
