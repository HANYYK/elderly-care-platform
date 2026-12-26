<script setup lang="ts">
import CommunityHelp from '@/components/CommunityHelp.vue';
import PlanCard from '@/components/PlanCard.vue';
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { showFailToast, showImagePreview, showSuccessToast } from 'vant';
import {
  OrderStatusLabelMap,
  ServiceCategoryLabelMap,
  ShiftSlotLabelMap,
  formatDateTime,
  sanitizeTel,
  type EvaluationVO,
  type ExecutionRecordVO,
  type OrderDetailVO,
} from '@shared/index';
import { fetchAuthorizedFileBlobUrl } from '@/api/file';
import { useMobileAuthStore } from '@/stores/auth';
import { openConfirmDialog } from '@/utils/dialog';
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
const authStore = useMobileAuthStore();
const isFamilyPort = computed(() => authStore.isFamilyPort);

const SCORE_TEXT_MAP: Record<number, string> = {
  5: '非常满意',
  4: '满意',
  3: '一般',
  2: '较差',
  1: '不满意',
};

function scoreFeedbackText(score?: number | null): string {
  if (!score) return '';
  return SCORE_TEXT_MAP[score] ?? '';
}

const loading = ref(false);
const detail = ref<OrderDetailVO | null>(null);
const execution = ref<ExecutionRecordVO | null>(null);
const checkInPhotoBlobUrl = ref('');
const photoLoadFailed = ref(false);
const evaluation = ref<EvaluationVO | null>(null);

const contactTelHref = computed(() => {
  const clean = sanitizeTel(detail.value?.contactPhone);
  return clean ? `tel:${clean}` : '';
});

const parsedServiceTasks = computed(() => {
  const raw = detail.value?.serviceDetails;
  if (!raw) return '';
  try {
    const parsed = JSON.parse(raw) as { tasks?: string };
    return parsed?.tasks || '';
  } catch {
    return '';
  }
});

const parsedTaskResults = computed(() => {
  const raw = execution.value?.taskResults;
  if (!raw) return '';
  try {
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.join('、') : '';
  } catch {
    return '';
  }
});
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

const orderId = computed(() => {
  const num = Number(route.params.id);
  return Number.isFinite(num) && num > 0 ? num : 0;
});

let photoFetchSeq = 0;
let isUnmounted = false;

const guidance: Record<string, string> = {
  PAUSED: '该周期预约已暂停，恢复前不会安排上门服务。',
  PENDING_REVIEW: '请等待社区审核，暂未确认上门安排。',
  PENDING_DISPATCH: '社区正在安排服务人员，请留意通知。',
  DISPATCHED: '正在等待服务人员接单，请留意通知。',
  ACCEPTED: '服务人员已接单，请保持电话畅通。',
  IN_SERVICE: '服务进行中，请在服务结束后核对记录。',
  PENDING_CONFIRM: '请核对服务记录，确认服务是否完成。',
  COMPLETED: '服务已完成，您可以评价本次服务。',
  REVIEW_REJECTED: '请查看下方审核意见。',
};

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

  const nodes: ProgressNode[] = [
    { key: 'ACCEPTED', label: '已接单', time: acceptedTime, done: reached.has('ACCEPTED') },
  ];
  // 防御历史无 departTime 但已到达的数据：不渲染“已出发 暂未到达此节点”的矛盾节点
  if (departTime || !reached.has('ARRIVED')) {
    nodes.push({ key: 'DEPARTED', label: '已出发', time: departTime, done: reached.has('DEPARTED') });
  }
  nodes.push(
    { key: 'ARRIVED', label: '已到达', time: checkInTime, extra: travelExtra, done: reached.has('ARRIVED') },
    { key: 'IN_SERVICE', label: '服务中', time: checkInTime, done: reached.has('IN_SERVICE') },
    { key: 'PENDING_CONFIRM', label: '待确认', time: checkOutTime, done: reached.has('PENDING_CONFIRM') },
    { key: 'COMPLETED', label: '已完成', time: confirmedAt, done: reached.has('COMPLETED') },
  );
  return nodes;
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

function openCancelDialog() {
  cancelReason.value = '';
  cancelDialogOpen.value = true;
}

async function fetchDetail() {
  if (!orderId.value) return;
  const seq = ++photoFetchSeq;
  loading.value = true;
  try {
    const [detailRes, execRes, evalRes] = await Promise.all([
      getOrderDetailApi(orderId.value),
      getOrderExecutionApi(orderId.value),
      getOrderEvaluationApi(orderId.value),
    ]);
    if (isUnmounted || seq !== photoFetchSeq) return;
    detail.value = detailRes.data;
    execution.value = execRes.data;
    evaluation.value = evalRes.data;
    revokeCheckInPhoto();
    photoLoadFailed.value = false;
    const photoRef = execRes.data?.checkInPhotoUrl || execRes.data?.checkInPhotoKey;
    if (photoRef) {
      try {
        const objUrl = await fetchAuthorizedFileBlobUrl(photoRef);
        if (isUnmounted || seq !== photoFetchSeq) {
          URL.revokeObjectURL(objUrl);
        } else {
          checkInPhotoBlobUrl.value = objUrl;
        }
      } catch {
        checkInPhotoBlobUrl.value = '';
        photoLoadFailed.value = true;
      }
    }
  } catch {
    // 统一由拦截器提示
  } finally {
    if (seq === photoFetchSeq) loading.value = false;
  }
}

async function handleConfirmOrder() {
  if (confirmSubmitting.value || !detail.value) return;
  try {
    await openConfirmDialog({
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
  } catch {
    // 统一由拦截器提示
  } finally {
    confirmSubmitting.value = false;
  }
}

async function handleSubmitEvaluation() {
  if (evalSubmitting.value || !detail.value) return;
  evalSubmitting.value = true;
  try {
    await submitEvaluationApi(detail.value.id, {
      overallScore: evalForm.overallScore,
      punctualityScore: evalForm.punctualityScore,
      attitudeScore: evalForm.attitudeScore,
      commentText: evalForm.commentText.trim() || undefined,
    });
    showSuccessToast('评价已提交');
    await fetchDetail();
  } catch {
    // 统一由拦截器提示
  } finally {
    evalSubmitting.value = false;
  }
}

async function submitCancel() {
  if (cancelSubmitting.value || !detail.value) return;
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
  } catch {
    // 统一由拦截器提示
  } finally {
    cancelSubmitting.value = false;
  }
}

watch(orderId, () => {
  detail.value = null;
  execution.value = null;
  evaluation.value = null;
  cancelDialogOpen.value = false;
  Object.assign(evalForm, { overallScore: 5, punctualityScore: 5, attitudeScore: 5, commentText: '' });
  revokeCheckInPhoto();
  fetchDetail();
});

onMounted(fetchDetail);
onBeforeUnmount(() => {
  isUnmounted = true;
  photoFetchSeq++;
  revokeCheckInPhoto();
});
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
          <p v-if="detail.orderStatus === 'ACCEPTED' && detail.departTime">服务人员已出发，请保持电话畅通。</p>
          <p v-else-if="guidance[detail.orderStatus]">{{ guidance[detail.orderStatus] }}</p>
          <div class="status-no">订单编号：{{ detail.orderNo }}</div>
        </section>

        <PlanCard v-if="detail.planId" :key="detail.id" :order="detail" @changed="fetchDetail" />

        <section
          v-if="!['CANCELLED', 'REVIEW_REJECTED', 'PAUSED'].includes(detail.orderStatus)"
          class="elder-card info-card"
        >
          <h2 class="elder-section-heading card-heading">服务进度</h2>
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
                <div class="progress-time">
                  {{ node.time ? formatDateTime(node.time) : node.done ? '已完成' : '尚未进行' }}
                </div>
              </div>
            </li>
          </ol>
        </section>

        <section class="elder-card info-card">
          <h2 class="elder-section-heading card-heading">服务内容与费用</h2>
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
          <h2 class="elder-section-heading card-heading">老人与联系信息</h2>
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
            <a v-if="contactTelHref" :href="contactTelHref" class="detail-tel-link">
              <van-icon name="phone-o" size="17" aria-hidden="true" />
              <span>{{ detail.contactPhone }}</span>
            </a>
            <span v-else class="kv-val">{{ detail.contactPhone || '-' }}</span>
          </div>
          <div class="kv-row-vertical">
            <span class="kv-key">上门地址</span>
            <span class="kv-val-left">{{ detail.serviceAddress }}</span>
          </div>
          <p v-if="parsedServiceTasks" class="detail-sub-line">服务事项 · {{ parsedServiceTasks }}</p>
          <div v-if="detail.remark" class="kv-row-vertical">
            <span class="kv-key">预约说明</span>
            <span class="kv-val-left">{{ detail.remark }}</span>
          </div>
        </section>

        <section v-if="detail.reviewRemark || detail.cancelReason" class="elder-card info-card">
          <h2 class="elder-section-heading card-heading">处理与变更记录</h2>
          <div v-if="detail.reviewRemark" class="kv-row-vertical">
            <span class="kv-key">审核意见</span>
            <span class="kv-val-left">{{ detail.reviewRemark }}</span>
          </div>
          <div v-if="detail.cancelReason" class="kv-row-vertical">
            <span class="kv-key">取消原因</span>
            <span class="kv-val-left danger">{{ detail.cancelReason }}</span>
          </div>
        </section>

        <section v-if="execution" class="elder-card info-card">
          <h2 class="elder-section-heading card-heading">{{ execution.checkOutTime ? '服务完成报告' : '上门服务签到凭证' }}</h2>
          <template v-if="execution.checkOutTime">
            <p class="report-text">{{ execution.serviceSummary || '暂无服务总结' }}</p>
            <div class="kv-row">
              <span class="kv-key">服务时长</span>
              <span class="kv-val strong">{{ execution.serviceMinutes == null ? '未记录' : execution.serviceMinutes + ' 分钟' }}</span>
            </div>
            <p v-if="parsedTaskResults" class="detail-sub-line">已完成 · {{ parsedTaskResults || '无' }}</p>
            <p v-if="execution.careAdvice" class="report-text">后续注意事项　{{ execution.careAdvice }}</p>
            <section v-if="execution.abnormalNote" class="follow">
              <strong>异常情况 · {{ detail.followStatus === 'CLOSED' ? '已处理' : detail.followStatus === 'PROCESSING' ? '社区跟进中' : '待社区跟进' }}</strong>
              <p class="report-text">{{ execution.abnormalNote }}</p>
              <p v-if="detail.followStartedAt">受理于 {{ formatDateTime(detail.followStartedAt) }}</p>
              <p v-if="detail.followResult" class="report-text">处理结果　{{ detail.followResult }}</p>
              <p v-if="detail.followClosedAt">完成于 {{ formatDateTime(detail.followClosedAt) }}</p>
              <van-button v-else plain round size="small" @click="fetchDetail">刷新进度</van-button>
            </section>
            <p v-else class="detail-sub-line">本次未记录异常</p>
          </template>
          <div class="kv-row">
            <span class="kv-key">服务人员</span>
            <span class="kv-val strong">{{ execution.staffName }}</span>
          </div>
          <div class="kv-row">
            <span class="kv-key">签到时间</span>
            <span class="kv-val">{{ formatDateTime(execution.checkInTime) }}</span>
          </div>
          <div v-if="execution.checkOutTime" class="kv-row">
            <span class="kv-key">完工时间</span>
            <span class="kv-val">{{ formatDateTime(execution.checkOutTime) }}</span>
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
          <div v-else-if="photoLoadFailed" class="proof-photo-retry">
            <span>签到照片暂时未能加载</span>
            <van-button plain size="small" round type="primary" @click="fetchDetail">重新加载</van-button>
          </div>
        </section>

        <!-- 待用户确认：显示确认完成操作卡片 -->
        <section v-if="canConfirm" class="elder-card info-card confirm-card">
          <h2 class="elder-section-heading card-heading">待确认完成</h2>
          <p class="hint-text">请核对服务记录，确认服务已完成</p>
          <van-button
            type="primary"
            size="large"
            block
            round
            :loading="confirmSubmitting"
            @click="handleConfirmOrder"
          >
            {{ isFamilyPort ? `为 ${detail.elderName} 确认完成` : '确认完成' }}
          </van-button>
        </section>

        <!-- 已完成待评价：显示多维评价表单（3 个 34px van-rate + 文字反馈 + 文本域） -->
        <section v-if="canEvaluate" class="elder-card info-card eval-card">
          <h2 class="elder-section-heading card-heading">请对本次服务进行评价</h2>

          <div class="rate-block">
            <div class="rate-head">
              <span class="rate-label">综合满意度</span>
              <span class="rate-feedback">{{ scoreFeedbackText(evalForm.overallScore) }}</span>
            </div>
            <van-rate
              v-model="evalForm.overallScore"
              :size="34"
              gutter="8"
              color="#f59e0b"
              void-color="#cbd5e1"
            />
          </div>

          <div class="rate-block">
            <div class="rate-head">
              <span class="rate-label">准时到达</span>
              <span class="rate-feedback">{{ scoreFeedbackText(evalForm.punctualityScore) }}</span>
            </div>
            <van-rate
              v-model="evalForm.punctualityScore"
              :size="34"
              gutter="8"
              color="#f59e0b"
              void-color="#cbd5e1"
            />
          </div>

          <div class="rate-block">
            <div class="rate-head">
              <span class="rate-label">服务态度</span>
              <span class="rate-feedback">{{ scoreFeedbackText(evalForm.attitudeScore) }}</span>
            </div>
            <van-rate
              v-model="evalForm.attitudeScore"
              :size="34"
              gutter="8"
              color="#f59e0b"
              void-color="#cbd5e1"
            />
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
            {{ isFamilyPort ? '代为提交评价' : '提交评价' }}
          </van-button>
        </section>

        <!-- 已评价：展示感谢评价卡片与只读星级 -->
        <section v-if="evaluation" class="elder-card info-card eval-done-card">
          <div class="eval-done-head">
            <h2 class="elder-section-heading card-heading" style="margin: 0">感谢评价</h2>
            <van-tag type="success" size="large">已完成评价</van-tag>
          </div>
          <div class="rate-row">
            <span class="rate-label">综合满意度</span>
            <div class="rate-readonly-right">
              <van-rate :model-value="evaluation.overallScore" readonly :size="22" color="#f59e0b" />
              <span class="rate-feedback">{{ scoreFeedbackText(evaluation.overallScore) }}</span>
            </div>
          </div>
          <div class="rate-row">
            <span class="rate-label">准时到达</span>
            <div class="rate-readonly-right">
              <van-rate :model-value="evaluation.punctualityScore" readonly :size="22" color="#f59e0b" />
              <span class="rate-feedback">{{ scoreFeedbackText(evaluation.punctualityScore) }}</span>
            </div>
          </div>
          <div class="rate-row">
            <span class="rate-label">服务态度</span>
            <div class="rate-readonly-right">
              <van-rate :model-value="evaluation.attitudeScore" readonly :size="22" color="#f59e0b" />
              <span class="rate-feedback">{{ scoreFeedbackText(evaluation.attitudeScore) }}</span>
            </div>
          </div>
          <div v-if="evaluation.commentText" class="comment-box">
            “{{ evaluation.commentText }}”
          </div>
          <div class="eval-meta">
            评价人：{{ evaluation.evaluatorName }} · {{ formatDateTime(evaluation.createTime) }}
          </div>
        </section>

        <CommunityHelp v-if="['DISPATCHED', 'ACCEPTED'].includes(detail.orderStatus)" :community-id="detail.communityId" />
        <div class="bottom-actions">
          <van-button
            v-if="['COMPLETED', 'EVALUATED', 'CANCELLED', 'REVIEW_REJECTED'].includes(detail.orderStatus)"
            type="primary" size="large" block round
            :to="{ path: '/booking', query: { repeatId: detail.id, elderId: detail.elderId, serviceItemId: detail.serviceItemId } }"
          >再约一次 · 核对日期与价格</van-button>
          <van-button
            v-if="canCancel"
            type="danger"
            size="large"
            block
            round
            @click="openCancelDialog"
          >
            取消此预约订单
          </van-button>
          <van-button plain type="primary" size="large" block round @click="router.push('/orders')">
            {{ isFamilyPort ? '返回服务记录' : '返回我的订单' }}
          </van-button>
        </div>
      </template>

      <div v-else class="elder-card empty-detail-card">
        <van-empty description="订单不存在或已失效" />
        <van-button type="primary" size="large" block round @click="router.push('/orders')">
          {{ isFamilyPort ? '返回服务记录' : '返回我的订单' }}
        </van-button>
      </div>
    </van-skeleton>

    <van-popup v-model:show="cancelDialogOpen" position="bottom" round closeable teleport="body" close-on-popstate>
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
.report-text {
  margin: 0;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  line-height: 1.7;
}

.follow {
  margin: 8px 0;
  padding: 14px;
  background: #fff4df;
  color: #813910;
  border-radius: 14px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.detail-page {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.status-banner {
  border-radius: 16px;
  padding: 1.15rem 1.1rem;
  background: var(--elder-hero-gradient);
  color: #ffffff;
}

.status-label {
  font-size: var(--elder-scale-small);
  opacity: 0.9;
}

.status-value {
  margin-top: 0.2rem;
  font-size: var(--elder-scale-hero);
  font-weight: 800;
}

.status-no {
  margin-top: 0.35rem;
  font-size: var(--elder-scale-small);
  opacity: 0.92;
}

.info-card {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
}

.card-heading {
  margin: 0 0 0.2rem;
}

.kv-row {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.25rem 0.75rem;
  font-size: var(--elder-scale-body);
}

.kv-row-vertical {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.25rem;
  font-size: var(--elder-scale-body);
  padding-top: 0.25rem;
  border-top: 1px solid #f1f5f9;
}

.kv-key {
  color: var(--elder-text-muted);
  flex-shrink: 0;
}

.kv-val {
  min-width: 0;
  color: var(--elder-text-primary);
  text-align: right;
  word-break: break-word;
}

.kv-val-left {
  color: var(--elder-text-primary);
  text-align: left;
  line-height: 1.5;
  word-break: break-word;
}

.kv-val.strong {
  font-weight: 700;
}

.kv-val.price {
  font-weight: 800;
  color: var(--elder-brand-text);
}

.kv-val.danger,
.kv-val-left.danger {
  color: var(--elder-urgent-text);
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

.rate-block {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  padding: 0.55rem 0.7rem;
  border-radius: 12px;
  background: #ffffff;
}

.rate-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.rate-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 0.5rem;
}

.rate-readonly-right {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
}

.rate-label {
  font-size: var(--elder-scale-body);
  font-weight: 600;
  color: var(--elder-text-primary);
}

.rate-feedback {
  font-size: var(--elder-scale-small);
  font-weight: 600;
  color: #b45309;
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
  font-size: var(--elder-scale-small);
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
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.proof-photo-retry {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding: 0.6rem 0.75rem;
  border-radius: 10px;
  background: #f8fafc;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.detail-tel-link {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  min-height: 40px;
  padding: 0.15rem 0.65rem;
  border-radius: 999px;
  background: var(--elder-brand-soft);
  color: var(--elder-brand-text);
  font-weight: 700;
  text-decoration: none;
}

.detail-sub-line {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
  line-height: 1.55;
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
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.25rem 0.5rem;
}

.progress-label {
  font-size: var(--elder-scale-body);
  font-weight: 600;
}

.progress-node.is-done .progress-label {
  color: var(--elder-text-primary);
}

.progress-extra {
  font-size: var(--elder-scale-small);
  font-weight: 600;
  color: var(--elder-brand-text);
  background: #f0fdfa;
  border: 1px solid #99f6e4;
  border-radius: 999px;
  padding: 0.08rem 0.5rem;
}

.progress-time {
  margin-top: 0.12rem;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.progress-node.is-done .progress-time {
  color: var(--elder-text-secondary);
}
</style>
