<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { showConfirmDialog, showFailToast, showImagePreview, showSuccessToast } from 'vant';
import {
  OrderStatusLabelMap,
  ServiceCategoryLabelMap,
  ShiftSlotLabelMap,
  type EvaluationVO,
  type ExecutionRecordVO,
  type OrderDetailVO,
} from '@shared/index';
import { fetchAuthorizedFileBlobUrl } from '@/api/file';
import {
  cancelOrderApi,
  confirmOrderApi,
  getOrderDetailApi,
  getOrderEvaluationApi,
  getOrderExecutionApi,
  submitEvaluationApi,
} from '@/api/order';

const route = useRoute();
const router = useRouter();

const loading = ref(false);
const detail = ref<OrderDetailVO | null>(null);
const execution = ref<ExecutionRecordVO | null>(null);
const checkInPhotoBlobUrl = ref('');
const evaluation = ref<EvaluationVO | null>(null);
const cancelDialogOpen = ref(false);
const cancelSubmitting = ref(false);
const cancelReason = ref('');
const confirmSubmitting = ref(false);
const evalSubmitting = ref(false);
const evalForm = reactive({
  overallScore: 5,
  punctualityScore: 5,
  attitudeScore: 5,
  commentText: '',
});

const orderId = computed(() => Number(route.params.id));

const canCancel = computed(() => {
  const st = detail.value?.orderStatus;
  return st === 'PENDING_REVIEW' || st === 'PENDING_DISPATCH';
});

const canConfirm = computed(() => detail.value?.orderStatus === 'PENDING_CONFIRM');
const canEvaluate = computed(() => detail.value?.orderStatus === 'COMPLETED');

interface ProgressNode {
  key: string;
  label: string;
  time: string | null;
  extra?: string;
  done: boolean;
}

// 服务进度 6 节点：已接单 → 已出发 → 已到达 → 服务中 → 待确认 → 已完成（无时间则灰显）
const progressNodes = computed<ProgressNode[]>(() => {
  const d = detail.value;
  if (!d) return [];
  const acceptedDispatch = d.dispatches?.find((item) => item.dispatchStatus === 'ACCEPTED');
  const acceptedTime = acceptedDispatch?.respondedAt || null;
  const departTime = d.departTime || null;
  const checkInTime = d.checkInTime || execution.value?.checkInTime || null;
  const checkOutTime = execution.value?.checkOutTime || null;
  const confirmedAt = execution.value?.confirmedAt || null;
  const st = d.orderStatus;

  const reached = new Set<string>();
  if (['ACCEPTED', 'IN_SERVICE', 'PENDING_CONFIRM', 'COMPLETED', 'EVALUATED'].includes(st)) {
    reached.add('ACCEPTED');
  }
  if (departTime) {
    reached.add('DEPARTED');
  }
  if (checkInTime || ['IN_SERVICE', 'PENDING_CONFIRM', 'COMPLETED', 'EVALUATED'].includes(st)) {
    reached.add('ARRIVED');
    reached.add('IN_SERVICE');
  }
  if (['PENDING_CONFIRM', 'COMPLETED', 'EVALUATED'].includes(st)) {
    reached.add('PENDING_CONFIRM');
  }
  if (['COMPLETED', 'EVALUATED'].includes(st)) {
    reached.add('COMPLETED');
  }

  const travelExtra =
    d.travelMinutes !== null && d.travelMinutes !== undefined ? `路程 ${d.travelMinutes} 分钟` : undefined;

  return [
    { key: 'ACCEPTED', label: '已接单', time: acceptedTime, done: reached.has('ACCEPTED') },
    { key: 'DEPARTED', label: '已出发', time: departTime, done: reached.has('DEPARTED') },
    { key: 'ARRIVED', label: '已到达', time: checkInTime, extra: travelExtra, done: reached.has('ARRIVED') },
    { key: 'IN_SERVICE', label: '服务中', time: checkInTime, done: reached.has('IN_SERVICE') },
    { key: 'PENDING_CONFIRM', label: '待确认', time: checkOutTime, done: reached.has('PENDING_CONFIRM') },
    { key: 'COMPLETED', label: '已完成', time: confirmedAt, done: reached.has('COMPLETED') },
  ];
});

function revokeCheckInPhoto() {
  if (checkInPhotoBlobUrl.value) {
    URL.revokeObjectURL(checkInPhotoBlobUrl.value);
    checkInPhotoBlobUrl.value = '';
  }
}

function previewCheckInPhoto() {
  if (checkInPhotoBlobUrl.value) {
    showImagePreview([checkInPhotoBlobUrl.value]);
  }
}

async function fetchDetail() {
  if (!orderId.value) return;
  loading.value = true;
  try {
    const [detailRes, execRes, evalRes] = await Promise.all([
      getOrderDetailApi(orderId.value),
      getOrderExecutionApi(orderId.value),
      getOrderEvaluationApi(orderId.value),
    ]);
    detail.value = detailRes.data;
    execution.value = execRes.data;
    evaluation.value = evalRes.data;
    revokeCheckInPhoto();
    const photoRef = execRes.data?.checkInPhotoUrl || execRes.data?.checkInPhotoKey;
    if (photoRef) {
      try {
        checkInPhotoBlobUrl.value = await fetchAuthorizedFileBlobUrl(photoRef);
      } catch {
        checkInPhotoBlobUrl.value = '';
      }
    }
  } finally {
    loading.value = false;
  }
}

async function handleConfirmOrder() {
  if (!detail.value) return;
  try {
    await showConfirmDialog({
      title: '确认服务完成',
      message: '请确认服务人员已按约定完成上门服务，确认后即可对本次服务进行评价。',
      confirmButtonText: '确认完成',
      cancelButtonText: '暂不确认',
    });
  } catch {
    return;
  }

  confirmSubmitting.value = true;
  try {
    await confirmOrderApi(detail.value.id);
    showSuccessToast('已确认服务完成');
    await fetchDetail();
  } finally {
    confirmSubmitting.value = false;
  }
}

async function handleSubmitEvaluation() {
  if (!detail.value) return;
  evalSubmitting.value = true;
  try {
    await submitEvaluationApi(detail.value.id, {
      overallScore: evalForm.overallScore,
      punctualityScore: evalForm.punctualityScore,
      attitudeScore: evalForm.attitudeScore,
      commentText: evalForm.commentText.trim() || undefined,
    });
    showSuccessToast('感谢评价，您的反馈对我们非常重要');
    await fetchDetail();
  } finally {
    evalSubmitting.value = false;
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
onBeforeUnmount(revokeCheckInPhoto);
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

        <section
          v-if="detail.orderStatus !== 'CANCELLED' && detail.orderStatus !== 'REVIEW_REJECTED'"
          class="elder-card info-card"
        >
          <h2 class="card-heading">服务进度</h2>
          <ol class="progress-list">
            <li
              v-for="node in progressNodes"
              :key="node.key"
              class="progress-node"
              :class="{ 'is-done': node.done }"
            >
              <span class="progress-dot" aria-hidden="true" />
              <div class="progress-body">
                <div class="progress-head">
                  <span class="progress-label">{{ node.label }}</span>
                  <span v-if="node.extra" class="progress-extra">{{ node.extra }}</span>
                </div>
                <div class="progress-time">{{ node.time || '暂未到达此节点' }}</div>
              </div>
            </li>
          </ol>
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

        <section v-if="execution" class="elder-card info-card">
          <h2 class="card-heading">上门服务签到凭证</h2>
          <div class="kv-row">
            <span class="kv-key">服务人员</span>
            <span class="kv-val strong">{{ execution.staffName }}</span>
          </div>
          <div class="kv-row">
            <span class="kv-key">签到时间</span>
            <span class="kv-val">{{ execution.checkInTime || '-' }}</span>
          </div>
          <div v-if="execution.checkOutTime" class="kv-row">
            <span class="kv-key">完工时间</span>
            <span class="kv-val">{{ execution.checkOutTime }}</span>
          </div>
          <div v-if="checkInPhotoBlobUrl" class="proof-photo-box">
            <van-image
              :src="checkInPhotoBlobUrl"
              width="132"
              height="132"
              fit="cover"
              radius="10"
              class="proof-photo-img"
              @click="previewCheckInPhoto"
            />
            <span class="proof-photo-tip">点击照片查看大图</span>
          </div>
        </section>

        <!-- 待用户确认：显示确认完成操作卡片 -->
        <section v-if="canConfirm" class="elder-card info-card confirm-card">
          <h2 class="card-heading">服务已完成，请您核对确认</h2>
          <p class="hint-text">服务人员已提交完工记录，如本次上门服务无误，请点击下方按钮确认完成。</p>
          <van-button
            type="primary"
            size="large"
            block
            round
            :loading="confirmSubmitting"
            @click="handleConfirmOrder"
          >
            确认完成
          </van-button>
        </section>

        <!-- 已完成待评价：显示多维评价表单（3 个 van-rate + 文本域） -->
        <section v-if="canEvaluate" class="elder-card info-card eval-card">
          <h2 class="card-heading">请对本次服务进行评价</h2>
          <div class="rate-row">
            <span class="rate-label">综合满意度</span>
            <van-rate v-model="evalForm.overallScore" :size="26" color="#f59e0b" void-color="#cbd5e1" />
          </div>
          <div class="rate-row">
            <span class="rate-label">准时到达</span>
            <van-rate v-model="evalForm.punctualityScore" :size="26" color="#f59e0b" void-color="#cbd5e1" />
          </div>
          <div class="rate-row">
            <span class="rate-label">服务态度</span>
            <van-rate v-model="evalForm.attitudeScore" :size="26" color="#f59e0b" void-color="#cbd5e1" />
          </div>
          <textarea
            v-model="evalForm.commentText"
            rows="3"
            maxlength="500"
            placeholder="写下您对服务人员或服务过程的评价与建议（选填）"
            class="reason-textarea"
          />
          <van-button
            type="primary"
            size="large"
            block
            round
            :loading="evalSubmitting"
            @click="handleSubmitEvaluation"
          >
            提交评价
          </van-button>
        </section>

        <!-- 已评价：展示感谢评价卡片与只读星级 -->
        <section v-if="evaluation" class="elder-card info-card eval-done-card">
          <div class="eval-done-head">
            <h2 class="card-heading" style="margin: 0">感谢评价</h2>
            <van-tag type="success" size="large">已完成评价</van-tag>
          </div>
          <div class="rate-row">
            <span class="rate-label">综合满意度</span>
            <van-rate :model-value="evaluation.overallScore" readonly :size="22" color="#f59e0b" />
          </div>
          <div class="rate-row">
            <span class="rate-label">准时到达</span>
            <van-rate :model-value="evaluation.punctualityScore" readonly :size="22" color="#f59e0b" />
          </div>
          <div class="rate-row">
            <span class="rate-label">服务态度</span>
            <van-rate :model-value="evaluation.attitudeScore" readonly :size="22" color="#f59e0b" />
          </div>
          <div v-if="evaluation.commentText" class="comment-box">
            “{{ evaluation.commentText }}”
          </div>
          <div class="eval-meta">
            评价人：{{ evaluation.evaluatorName }} · {{ evaluation.createTime }}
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

.confirm-card,
.eval-card {
  border: 1.5px solid #99f6e4;
  background: #f0fdfa;
}

.eval-done-card {
  border: 1.5px solid #bbf7d0;
  background: #f0fdf4;
}

.hint-text {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
  line-height: 1.5;
}

.rate-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
}

.rate-label {
  font-size: var(--elder-scale-body);
  font-weight: 600;
  color: var(--elder-text-primary);
}

.eval-done-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.comment-box {
  padding: 0.65rem 0.75rem;
  border-radius: 10px;
  background: #ffffff;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-primary);
  line-height: 1.5;
}

.eval-meta {
  font-size: 0.85rem;
  color: var(--elder-text-muted);
}

.proof-photo-box {
  margin-top: 0.4rem;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.3rem;
}

.proof-photo-img {
  cursor: pointer;
  border: 1px solid var(--elder-border);
}

.proof-photo-tip {
  font-size: 0.85rem;
  color: var(--elder-text-secondary);
}

.progress-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 0.7rem;
}

.progress-node {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 0.65rem;
  padding-left: 0.15rem;
  color: var(--elder-text-muted);
}

.progress-node:not(:last-child)::after {
  content: '';
  position: absolute;
  left: 0.45rem;
  top: 1.05rem;
  bottom: -0.65rem;
  width: 2px;
  background-color: #e2e8f0;
}

.progress-node.is-done:not(:last-child)::after {
  background-color: #99f6e4;
}

.progress-dot {
  width: 0.72rem;
  height: 0.72rem;
  margin-top: 0.25rem;
  border-radius: 50%;
  background-color: #cbd5e1;
  flex-shrink: 0;
  position: relative;
  z-index: 1;
}

.progress-node.is-done .progress-dot {
  background-color: #0f766e;
}

.progress-body {
  flex: 1;
  min-width: 0;
}

.progress-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.progress-label {
  font-size: var(--elder-scale-body);
  font-weight: 600;
}

.progress-node.is-done .progress-label {
  color: var(--elder-text-primary);
}

.progress-extra {
  font-size: 0.82rem;
  font-weight: 600;
  color: #0f766e;
  background: #f0fdfa;
  border: 1px solid #99f6e4;
  border-radius: 999px;
  padding: 0.08rem 0.5rem;
}

.progress-time {
  margin-top: 0.12rem;
  font-size: 0.84rem;
  color: var(--elder-text-muted);
}

.progress-node.is-done .progress-time {
  color: var(--elder-text-secondary);
}
</style>
