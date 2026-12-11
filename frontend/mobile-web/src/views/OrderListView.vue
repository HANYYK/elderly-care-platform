<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { showFailToast, showSuccessToast } from 'vant';
import {
  OrderStatusLabelMap,
  ShiftSlotLabelMap,
  type OrderVO,
} from '@shared/index';
import { cancelOrderApi, pageOrdersApi } from '@/api/order';

const router = useRouter();

const STATUS_TABS = [
  { code: '', label: '全部' },
  { code: 'PENDING_REVIEW', label: '待审核' },
  { code: 'PENDING_DISPATCH', label: '待派单' },
  { code: 'IN_SERVICE', label: '服务中' },
  { code: 'PENDING_CONFIRM', label: '待确认' },
  { code: 'COMPLETED', label: '待评价' },
  { code: 'EVALUATED', label: '已评价' },
  { code: 'CANCELLED', label: '已取消' },
];

const loading = ref(false);
const activeStatus = ref('');
const orders = ref<OrderVO[]>([]);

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

async function fetchOrders() {
  loading.value = true;
  try {
    const res = await pageOrdersApi({
      pageNum: 1,
      pageSize: 30,
      orderStatus: activeStatus.value || undefined,
    });
    orders.value = res.data.records;
  } finally {
    loading.value = false;
  }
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
  } finally {
    cancelSubmitting.value = false;
  }
}

onMounted(fetchOrders);
</script>

<template>
  <div class="orders-page">
    <section class="top-bar">
      <span class="top-tip">查看预约进度或管理订单</span>
      <van-button type="primary" size="small" round @click="router.push('/booking')">
        我要预约
      </van-button>
    </section>

    <van-tabs
      v-model:active="activeStatus"
      sticky
      offset-top="54"
      shrink
      color="#0f766e"
      title-active-color="#0f766e"
      class="order-tabs"
      @change="fetchOrders"
    >
      <van-tab
        v-for="tab in STATUS_TABS"
        :key="tab.code"
        :name="tab.code"
        :title="tab.label"
      />
    </van-tabs>

    <van-skeleton title :row="5" :loading="loading">
      <div v-if="orders.length === 0" class="elder-card empty-box">
        <van-empty description="暂无服务订单">
          <template #image>
            <svg viewBox="0 0 120 100" width="96" height="80" fill="none" aria-hidden="true">
              <circle cx="60" cy="50" r="38" fill="#e7f1f0" />
              <rect x="38" y="28" width="44" height="48" rx="6" fill="#ffffff" stroke="#0f766e" stroke-width="2.5" />
              <path d="M47 44H73M47 54H68M47 64H62" stroke="#0f766e" stroke-width="2.5" stroke-linecap="round" />
            </svg>
          </template>
        </van-empty>
        <van-button type="primary" round @click="router.push('/booking')">
          立即预约社区服务
        </van-button>
      </div>

      <div v-else class="order-cards">
        <article
          v-for="order in orders"
          :key="order.id"
          class="elder-card order-card"
        >
          <div class="card-head" @click="router.push(`/orders/${order.id}`)">
            <h2 class="service-name">{{ order.serviceItemName }}</h2>
            <van-tag :type="statusTagType(order.orderStatus)" size="large">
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
    </van-skeleton>

    <van-popup v-model:show="cancelDialogOpen" position="bottom" round closeable>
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
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding: 0 0.15rem;
}

.top-tip {
  font-size: var(--elder-scale-body);
  font-weight: 600;
  color: var(--elder-text-secondary);
}

.order-tabs {
  border-radius: 12px;
  overflow: hidden;
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.05);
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
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  cursor: pointer;
}

.service-name {
  margin: 0;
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
  align-items: baseline;
  justify-content: space-between;
  gap: 0.5rem;
}

.order-amount {
  font-size: var(--elder-scale-title);
  font-weight: 800;
  color: var(--elder-brand);
  flex-shrink: 0;
}

.meta-line {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
}

.card-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding-top: 0.55rem;
  border-top: 1px solid #f1f5f9;
}

.order-no {
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
  word-break: break-all;
}

.footer-actions {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  flex-shrink: 0;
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
