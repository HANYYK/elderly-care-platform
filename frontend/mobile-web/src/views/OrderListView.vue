<script setup lang="ts">
import { usePagedList } from '@/composables/usePagedList';
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { showFailToast, showSuccessToast } from 'vant';
import { useMobileAuthStore } from '@/stores/auth';
import {
  OrderStatusLabelMap,
  ShiftSlotLabelMap,
  type ElderProfileVO,
  type OrderVO,
} from '@shared/index';
import { cancelOrderApi, listBookableEldersApi, pageOrdersApi } from '@/api/order';

const route = useRoute();
const router = useRouter();
const authStore = useMobileAuthStore();
const isFamilyPort = computed(() => authStore.isFamilyPort);

const STATUS_TABS = [
  { code: '', label: '全部' },
  { code: 'PAUSED', label: '已暂停' },
  { code: 'PENDING_REVIEW', label: '待审核' },
  { code: 'PENDING_DISPATCH', label: '待派单' },
  { code: 'DISPATCHED', label: '待接单' },
  { code: 'ACCEPTED', label: '已接单' },
  { code: 'IN_SERVICE', label: '服务中' },
  { code: 'PENDING_CONFIRM', label: '待确认' },
  { code: 'COMPLETED', label: '待评价' },
  { code: 'EVALUATED', label: '已评价' },
  { code: 'REVIEW_REJECTED', label: '已驳回' },
  { code: 'CANCELLED', label: '已取消' },
];

const refreshing = ref(false);
const activeStatus = ref('');
const selectedElderId = ref(Number(route.query.elderId) || 0);
const elders = ref<ElderProfileVO[]>([]);
const { rows: orders, loading, busy, failed, more, loadMore, reload } =
  usePagedList<OrderVO>(async (pageNum, pageSize) => (await pageOrdersApi({
    pageNum,
    pageSize,
    elderId: isFamilyPort.value ? selectedElderId.value || undefined : undefined,
    orderStatus: activeStatus.value || undefined,
  })).data);

async function fetchOrders() {
  try {
    await reload();
  } finally {
    refreshing.value = false;
  }
}

const cancelDialogOpen = ref(false);
const cancelSubmitting = ref(false);
const cancelingOrder = ref<OrderVO | null>(null);
const cancelReason = ref('');

function statusTagType(status: string): 'primary' | 'success' | 'warning' | 'danger' | 'default' {
  if (status === 'COMPLETED' || status === 'EVALUATED') return 'success';
  if (status === 'PENDING_REVIEW' || status === 'PENDING_DISPATCH' || status === 'PENDING_CONFIRM') {
    return 'warning';
  }
  if (status === 'REVIEW_REJECTED' || status === 'CANCELLED') return 'danger';
  return 'primary';
}

function canCancel(status: string): boolean {
  return status === 'PENDING_REVIEW' || status === 'PENDING_DISPATCH';
}

function statusAccentClass(status: string): string {
  if (status === 'PENDING_CONFIRM') return 'is-status-confirm';
  if (status === 'COMPLETED' || status === 'EVALUATED') return 'is-status-done';
  if (status === 'CANCELLED' || status === 'REVIEW_REJECTED') return 'is-status-urgent';
  return 'is-status-active';
}

function goBookingFromList() {
  if (isFamilyPort.value && selectedElderId.value) {
    router.push({ path: '/booking', query: { elderId: String(selectedElderId.value) } });
    return;
  }
  router.push('/booking');
}

async function fetchEldersIfFamily() {
  if (!isFamilyPort.value) return;
  try {
    const res = await listBookableEldersApi();
    elders.value = res.data.records;
  } catch {
    // 统一由拦截器提示
  }
}

async function handlePullRefresh() {
  await Promise.all([fetchEldersIfFamily(), fetchOrders()]);
}

function openCancelModal(order: OrderVO) {
  cancelingOrder.value = order;
  cancelReason.value = '';
  cancelDialogOpen.value = true;
}

async function submitCancel() {
  if (!cancelingOrder.value) return;
  if (!cancelReason.value.trim()) {
    showFailToast('请填写取消原因');
    return;
  }
  cancelSubmitting.value = true;
  try {
    await cancelOrderApi(cancelingOrder.value.id, {
      cancelReason: cancelReason.value.trim(),
    });
    showSuccessToast('订单已取消');
    cancelDialogOpen.value = false;
    await fetchOrders();
  } catch {
    // 统一由拦截器提示
  } finally {
    cancelSubmitting.value = false;
  }
}

watch([activeStatus, selectedElderId], () => {
  void fetchOrders();
});
watch(
  () => route.query.elderId,
  (val) => {
    selectedElderId.value = Number(val) || 0;
  },
);

onMounted(async () => {
  await Promise.all([fetchEldersIfFamily(), fetchOrders()]);
});
</script>

<template>
  <div class="orders-page">
    <section class="top-bar">
      <van-button type="primary" size="small" round @click="goBookingFromList">
        {{ isFamilyPort ? '为家人预约' : '立即预约' }}
      </van-button>
    </section>

    <div
      v-if="isFamilyPort && elders.length > 0"
      class="elder-filter-bar"
      role="group"
      aria-label="按绑定家人筛选"
    >
      <button
        type="button"
        class="elder-filter-chip touch-target"
        :class="{ 'is-active': selectedElderId === 0 }"
        @click="selectedElderId = 0"
      >
        全部家人
      </button>
      <button
        v-for="elder in elders"
        :key="elder.id"
        type="button"
        class="elder-filter-chip touch-target"
        :class="{ 'is-active': selectedElderId === elder.id }"
        @click="selectedElderId = elder.id"
      >
        {{ elder.name }}
      </button>
    </div>

    <van-tabs
      v-model:active="activeStatus"
      shrink
      :color="isFamilyPort ? '#1d4ed8' : '#0f766e'"
      :title-active-color="isFamilyPort ? '#1d4ed8' : '#0f5f59'"
      class="order-tabs"
    >
      <van-tab
        v-for="tab in STATUS_TABS"
        :key="tab.code"
        :name="tab.code"
        :title="tab.label"
      />
    </van-tabs>

    <van-pull-refresh v-model="refreshing" class="orders-pull-refresh" @refresh="handlePullRefresh">
      <van-skeleton title :row="5" :loading="loading">
      <van-button v-if="failed && !orders.length" block plain @click="loadMore">加载失败，点击重试</van-button>
      <div v-else-if="orders.length === 0" class="elder-card empty-box">
        <van-empty
          :description="activeStatus || selectedElderId !== 0 ? '没有符合条件的订单' : '暂无预约'"
        >
          <template #image>
            <svg viewBox="0 0 120 100" width="96" height="80" fill="none" aria-hidden="true">
              <circle cx="60" cy="50" r="38" fill="#e7f1f0" />
              <rect x="38" y="28" width="44" height="48" rx="6" fill="#ffffff" stroke="#0f766e" stroke-width="2.5" />
              <path d="M47 44H73M47 54H68M47 64H62" stroke="#0f766e" stroke-width="2.5" stroke-linecap="round" />
            </svg>
          </template>
        </van-empty>
        <van-button
          v-if="!activeStatus && selectedElderId === 0"
          type="primary"
          round
          @click="goBookingFromList"
        >
          去预约
        </van-button>
      </div>

      <div v-else class="order-cards">
        <article
          v-for="order in orders"
          :key="order.id"
          class="elder-card order-card"
          :class="isFamilyPort ? statusAccentClass(order.orderStatus) : ''"
        >
          <div class="card-head" @click="router.push(`/orders/${order.id}`)">
            <h2 class="service-name">{{ order.serviceItemName }}</h2>
            <van-tag :type="statusTagType(order.orderStatus)" size="large" class="status-tag">
              {{ OrderStatusLabelMap[order.orderStatus] ?? order.orderStatus }}
            </van-tag>
          </div>

          <div class="card-body" @click="router.push(`/orders/${order.id}`)">
            <div class="price-row">
              <span class="meta-line">服务对象：{{ order.elderName }}（{{ order.communityName }}）</span>
              <span class="order-amount">¥{{ Number(order.totalAmount).toFixed(2) }}</span>
            </div>
            <p class="meta-line">
              预约时间：{{ order.appointmentDate }} ·
              {{ ShiftSlotLabelMap[order.appointmentSlot] ?? order.appointmentSlot }}
            </p>
            <p class="meta-line">服务地址：{{ order.serviceAddress }}</p>
          </div>

          <div class="card-footer">
            <span class="order-no">订单号：{{ order.orderNo }}</span>
            <div class="footer-actions">
              <button
                v-if="canCancel(order.orderStatus)"
                type="button"
                class="cancel-link-btn touch-target"
                @click="openCancelModal(order)"
              >
                取消预约
              </button>
              <van-button
                plain
                type="primary"
                size="small"
                round
                @click="router.push(`/orders/${order.id}`)"
              >
                查看详情
              </van-button>
            </div>
          </div>
        </article>
      </div>
      <template v-if="orders.length">
        <van-button v-if="more" block plain round :loading="busy" @click="loadMore">
          {{ failed ? '加载失败，点击重试' : '加载更多' }}
        </van-button>
        <p v-else role="status" style="text-align: center">已显示全部记录</p>
      </template>
    </van-skeleton>
    </van-pull-refresh>

    <van-popup v-model:show="cancelDialogOpen" position="bottom" round closeable teleport="body" close-on-popstate>
      <div class="cancel-sheet">
        <h3 class="sheet-title">取消预约订单</h3>
        <p class="sheet-sub">订单号：{{ cancelingOrder?.orderNo }}</p>
        <textarea
          v-model="cancelReason"
          rows="3"
          maxlength="255"
          placeholder="请输入取消原因（例如：临时有事、时间冲突）"
          class="reason-textarea"
        />
        <div class="sheet-actions">
          <van-button block round @click="cancelDialogOpen = false">暂不取消</van-button>
          <van-button
            type="danger"
            block
            round
            :loading="cancelSubmitting"
            @click="submitCancel"
          >
            确认取消
          </van-button>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<style scoped>
.orders-page {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.top-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 0.5rem;
  padding: 0 0.15rem;
}

.order-tabs {
  position: sticky;
  top: calc(var(--mobile-content-pad, 0.9rem) * -1);
  z-index: 3;
  flex-shrink: 0;
  margin-inline: calc(var(--mobile-content-pad, 0.9rem) * -1);
  background: var(--elder-surface);
  border-bottom: 1px solid var(--elder-border);
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.04);
}

.elder-filter-bar {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  overflow-x: auto;
  padding-bottom: 0.15rem;
  scrollbar-width: none;
}

.elder-filter-bar::-webkit-scrollbar {
  display: none;
}

.elder-filter-chip {
  flex-shrink: 0;
  padding: 0 0.85rem;
  border-radius: 999px;
  border: 1.5px solid var(--elder-border);
  background: #ffffff;
  color: var(--elder-text-secondary);
  font-size: var(--elder-scale-small);
  font-weight: 600;
  white-space: nowrap;
  cursor: pointer;
}

.elder-filter-chip.is-active {
  border-color: var(--elder-brand);
  background: var(--elder-brand-soft);
  color: var(--elder-brand-text);
}

.orders-pull-refresh {
  min-height: 55vh;
}

.order-cards {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.order-card {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
}

.card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.5rem;
  cursor: pointer;
}

/* 状态标签字号放大后保持单行，由服务名称换行让位 */
.status-tag {
  flex-shrink: 0;
  white-space: nowrap;
}

.service-name {
  margin: 0;
  min-width: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.card-body {
  display: flex;
  flex-direction: column;
  gap: 0.3rem;
  cursor: pointer;
}

.price-row {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.25rem 0.5rem;
}

.order-amount {
  font-size: var(--elder-scale-title);
  font-weight: 800;
  color: var(--elder-brand-text);
  flex-shrink: 0;
}

.meta-line {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
}

/* 底部栏：订单号与操作按钮在窄屏/超大字下自动换行，操作区靠右 */
.card-footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding-top: 0.55rem;
  border-top: 1px solid #f1f5f9;
}

.order-no {
  flex: 1 1 11rem;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
  word-break: break-all;
}

.footer-actions {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  flex-shrink: 0;
  margin-left: auto;
}

.cancel-link-btn {
  border: none;
  background: transparent;
  padding: 0 0.35rem;
  color: var(--elder-text-muted);
  font-size: var(--elder-scale-small);
  font-weight: 600;
  text-decoration: underline;
  cursor: pointer;
}

.empty-box {
  text-align: center;
  padding: 1.5rem 1rem 2rem;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.75rem;
}

.cancel-sheet {
  padding: 1.25rem 1rem 1.5rem;
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.sheet-title {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.sheet-sub {
  margin: 0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.reason-textarea {
  width: 100%;
  padding: 0.75rem;
  border-radius: 10px;
  border: 1.5px solid var(--elder-border);
  font-size: var(--elder-scale-body);
}

.sheet-actions {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0.75rem;
}
</style>
