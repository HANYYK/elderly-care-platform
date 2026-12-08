<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { showFailToast, showSuccessToast } from 'vant';
import {
  OrderStatusLabelMap,
  ServiceCategoryLabelMap,
  ShiftSlotLabelMap,
  type OrderDetailVO,
} from '@shared/index';
import { cancelOrderApi, getOrderDetailApi } from '@/api/order';

const route = useRoute();
const router = useRouter();

const loading = ref(false);
const detail = ref<OrderDetailVO | null>(null);
const cancelDialogOpen = ref(false);
const cancelSubmitting = ref(false);
const cancelReason = ref('');

const orderId = computed(() => Number(route.params.id));

const canCancel = computed(() => {
  const st = detail.value?.orderStatus;
  return st === 'PENDING_REVIEW' || st === 'PENDING_DISPATCH';
});

async function fetchDetail() {
  if (!orderId.value) return;
  loading.value = true;
  try {
    const res = await getOrderDetailApi(orderId.value);
    detail.value = res.data;
  } finally {
    loading.value = false;
  }
}

async function submitCancel() {
  if (!detail.value) return;
  if (!cancelReason.value.trim()) {
    showFailToast('请填写取消原因');
    return;
  }
  cancelSubmitting.value = true;
  try {
    await cancelOrderApi(detail.value.id, { cancelReason: cancelReason.value.trim() });
    showSuccessToast('订单已取消');
    cancelDialogOpen.value = false;
    await fetchDetail();
  } finally {
    cancelSubmitting.value = false;
  }
}

onMounted(fetchDetail);
</script>

<template>
  <div class="detail-page">
    <van-skeleton title :row="6" :loading="loading">
      <template v-if="detail">
        <section class="status-banner">
          <div class="status-label">当前订单状态</div>
          <div class="status-value">
            {{ OrderStatusLabelMap[detail.orderStatus] ?? detail.orderStatus }}
          </div>
          <div class="status-no">订单编号：{{ detail.orderNo }}</div>
        </section>

        <section class="elder-card info-card">
          <h2 class="card-heading">服务内容与费用</h2>
          <div class="kv-row">
            <span class="kv-key">服务项目</span>
            <span class="kv-val strong">{{ detail.serviceItemName }}</span>
          </div>
          <div class="kv-row">
            <span class="kv-key">服务分类</span>
            <span class="kv-val">
              {{ ServiceCategoryLabelMap[detail.serviceItemCategory] ?? detail.serviceItemCategory }}
            </span>
          </div>
          <div class="kv-row">
            <span class="kv-key">参考金额</span>
            <span class="kv-val price">¥{{ Number(detail.totalAmount).toFixed(2) }}</span>
          </div>
          <div class="kv-row">
            <span class="kv-key">预约时间</span>
            <span class="kv-val">
              {{ detail.appointmentDate }} ·
              {{ ShiftSlotLabelMap[detail.appointmentSlot] ?? detail.appointmentSlot }}
            </span>
          </div>
        </section>

        <section class="elder-card info-card">
          <h2 class="card-heading">老人与联系信息</h2>
          <div class="kv-row">
            <span class="kv-key">被服务老人</span>
            <span class="kv-val">{{ detail.elderName }}</span>
          </div>
          <div class="kv-row">
            <span class="kv-key">所属社区</span>
            <span class="kv-val">{{ detail.communityName }}</span>
          </div>
          <div class="kv-row">
            <span class="kv-key">联系电话</span>
            <span class="kv-val">{{ detail.contactPhone }}</span>
          </div>
          <div class="kv-row">
            <span class="kv-key">上门地址</span>
            <span class="kv-val">{{ detail.serviceAddress }}</span>
          </div>
          <div v-if="detail.remark" class="kv-row">
            <span class="kv-key">预约说明</span>
            <span class="kv-val">{{ detail.remark }}</span>
          </div>
        </section>

        <section v-if="detail.reviewRemark || detail.cancelReason" class="elder-card info-card">
          <h2 class="card-heading">处理与变更记录</h2>
          <div v-if="detail.reviewRemark" class="kv-row">
            <span class="kv-key">审核意见</span>
            <span class="kv-val">{{ detail.reviewRemark }}</span>
          </div>
          <div v-if="detail.cancelReason" class="kv-row">
            <span class="kv-key">取消原因</span>
            <span class="kv-val danger">{{ detail.cancelReason }}</span>
          </div>
        </section>

        <div class="bottom-actions">
          <van-button
            v-if="canCancel"
            type="danger"
            size="large"
            block
            round
            @click="cancelDialogOpen = true"
          >
            取消此预约订单
          </van-button>
          <van-button plain type="primary" size="large" block round @click="router.push('/orders')">
            返回我的订单
          </van-button>
        </div>
      </template>
    </van-skeleton>

    <van-popup v-model:show="cancelDialogOpen" position="bottom" round closeable>
      <div class="cancel-sheet">
        <h3 class="sheet-title">确认取消预约</h3>
        <textarea
          v-model="cancelReason"
          rows="3"
          maxlength="255"
          placeholder="请输入取消原因"
          class="reason-textarea"
        />
        <div class="sheet-actions">
          <van-button block round @click="cancelDialogOpen = false">返回</van-button>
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
.detail-page {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.status-banner {
  border-radius: 16px;
  padding: 1.15rem 1.1rem;
  background: linear-gradient(135deg, #0f766e, #0d9488);
  color: #ffffff;
}

.status-label {
  font-size: 0.9rem;
  opacity: 0.9;
}

.status-value {
  margin-top: 0.2rem;
  font-size: var(--elder-scale-hero);
  font-weight: 800;
}

.status-no {
  margin-top: 0.35rem;
  font-size: 0.9rem;
  opacity: 0.92;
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
  justify-content: space-between;
  gap: 0.75rem;
  font-size: var(--elder-scale-body);
}

.kv-key {
  color: var(--elder-text-muted);
  flex-shrink: 0;
}

.kv-val {
  color: var(--elder-text-primary);
  text-align: right;
}

.kv-val.strong {
  font-weight: 700;
}

.kv-val.price {
  font-weight: 800;
  color: var(--elder-brand);
}

.kv-val.danger {
  color: var(--elder-urgent);
}

.bottom-actions {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
  margin-top: 0.25rem;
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
