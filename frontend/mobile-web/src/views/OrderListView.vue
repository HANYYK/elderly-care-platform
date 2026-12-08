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

function selectStatus(code: string) {
  activeStatus.value = code;
  fetchOrders();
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
    <section class="elder-card top-panel">
      <div class="top-header">
        <span class="top-tip">查看预约进度或取消待处理订单</span>
        <van-button type="primary" size="small" round @click="router.push('/booking')">
          我要预约
        </van-button>
      </div>

      <div class="status-chips" role="group" aria-label="订单状态筛选">
        <button
          v-for="tab in STATUS_TABS"
          :key="tab.code"
          type="button"
          class="chip-btn touch-target"
          :class="{ 'is-active': activeStatus === tab.code }"
          @click="selectStatus(tab.code)"
        >
          {{ tab.label }}
        </button>
      </div>
    </section>

    <van-skeleton title :row="5" :loading="loading">
      <div v-if="orders.length === 0" class="elder-card empty-box">
        <p class="empty-title">暂无服务订单</p>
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
            <span class="order-no">{{ order.orderNo }}</span>
            <van-tag :type="statusTagType(order.orderStatus)" size="large">
              {{ OrderStatusLabelMap[order.orderStatus] ?? order.orderStatus }}
            </van-tag>
          </div>

          <div class="card-body" @click="router.push(`/orders/${order.id}`)">
            <div class="service-row">
              <h2 class="service-name">{{ order.serviceItemName }}</h2>
              <span class="order-amount">¥{{ Number(order.totalAmount).toFixed(2) }}</span>
            </div>
            <p class="meta-line">服务对象：{{ order.elderName }}（{{ order.communityName }}）</p>
            <p class="meta-line">
              预约时间：{{ order.appointmentDate }} ·
              {{ ShiftSlotLabelMap[order.appointmentSlot] ?? order.appointmentSlot }}
            </p>
            <p class="meta-line">服务地址：{{ order.serviceAddress }}</p>
          </div>

          <div class="card-actions">
            <van-button
              plain
              type="primary"
              round
              class="action-btn"
              @click="router.push(`/orders/${order.id}`)"
            >
              查看详情
            </van-button>
            <van-button
              v-if="canCancel(order.orderStatus)"
              plain
              type="danger"
              round
              class="action-btn"
              @click="openCancelModal(order)"
            >
              取消预约
            </van-button>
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
  gap: 0.9rem;
}

.top-panel {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.top-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.top-tip {
  font-size: var(--elder-scale-body);
  font-weight: 600;
  color: var(--elder-text-secondary);
}

.status-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
}

.chip-btn {
  padding: 0.4rem 0.85rem;
  border-radius: 999px;
  border: 1.5px solid var(--elder-border);
  background: #ffffff;
  color: var(--elder-text-secondary);
  font-size: 0.95rem;
  font-weight: 600;
  cursor: pointer;
}

.chip-btn.is-active {
  border-color: var(--elder-brand);
  background: var(--elder-brand);
  color: #ffffff;
}

.order-cards {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.order-card {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding-bottom: 0.5rem;
  border-bottom: 1px dashed var(--elder-border);
}

.order-no {
  font-size: 0.9rem;
  color: var(--elder-text-muted);
}

.service-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.5rem;
}

.service-name {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.order-amount {
  font-size: var(--elder-scale-title);
  font-weight: 800;
  color: var(--elder-brand);
}

.meta-line {
  margin: 0.3rem 0 0;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
}

.card-actions {
  display: flex;
  gap: 0.65rem;
  margin-top: 0.25rem;
}

.action-btn {
  flex: 1;
}

.empty-box {
  text-align: center;
  padding: 2rem 1rem;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.85rem;
}

.empty-title {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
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
  font-size: 0.95rem;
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
