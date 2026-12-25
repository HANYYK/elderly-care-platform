<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { showFailToast, showSuccessToast, type UploaderFileListItem } from 'vant';
import {
  OrderStatus,
  OrderStatusLabelMap,
  ShiftSlotLabelMap,
  sanitizeTel,
  type OrderVO,
} from '@shared/index';
import { uploadPhotoApi } from '@/api/file';
import {
  acceptDispatchApi,
  checkInOrderApi,
  pageOrdersApi,
  rejectDispatchApi,
  submitOrderExecutionApi,
} from '@/api/order';
import { openConfirmDialog } from '@/utils/dialog';
import { compressCheckInPhoto } from '@/utils/imageCompress';

type StaffTaskTab = 'DISPATCHED' | 'IN_SERVICE' | 'PENDING_CONFIRM' | 'COMPLETED';

const router = useRouter();

const activeTab = ref<StaffTaskTab>('DISPATCHED');
const emptyDescription = computed(() =>
  activeTab.value === 'COMPLETED' ? '还没有完成的服务' : '暂无待服务订单',
);
const loading = ref(false);
const refreshing = ref(false);
const acceptingOrderId = ref<number | null>(null);
const taskList = ref<OrderVO[]>([]);

// 拒单弹窗状态
const rejectPopupVisible = ref(false);
const rejectSubmitting = ref(false);
const rejectTarget = ref<OrderVO | null>(null);
const rejectReason = ref('');

// 上门签到凭证弹窗状态（拍照必填 + 5秒定位可选）
const checkInPopupVisible = ref(false);
const checkInSubmitting = ref(false);
const checkInTarget = ref<OrderVO | null>(null);
const uploaderFiles = ref<UploaderFileListItem[]>([]);
const checkInPhotoKey = ref('');
const geoStatus = ref<'idle' | 'locating' | 'ok' | 'unavailable'>('idle');
const geoErrorHint = ref('未获取定位，仍可拍照签到');
const geoCoords = reactive<{ lng?: number; lat?: number }>({
  lng: undefined,
  lat: undefined,
});

function buildTelHref(phone?: string | null): string {
  const clean = sanitizeTel(phone);
  return clean ? `tel:${clean}` : '';
}

// 完工提交弹窗状态
const submitPopupVisible = ref(false);
const submitSubmitting = ref(false);
const submitTarget = ref<OrderVO | null>(null);
const submitForm = reactive({
  serviceSummary: '',
  abnormalNote: '',
});

async function fetchTasks(silent = false) {
  if (!silent) {
    loading.value = true;
  }
  try {
    if (activeTab.value === 'IN_SERVICE') {
      // 合并已接单待签到(ACCEPTED)与服务执行中(IN_SERVICE)，确保接单后可直接发起上门签到
      const [acceptedRes, inServiceRes] = await Promise.all([
        pageOrdersApi({
          pageNum: 1,
          pageSize: 50,
          orderStatus: OrderStatus.ACCEPTED,
          assignedToMe: true,
        }),
        pageOrdersApi({
          pageNum: 1,
          pageSize: 50,
          orderStatus: OrderStatus.IN_SERVICE,
          assignedToMe: true,
        }),
      ]);
      taskList.value = [...acceptedRes.data.records, ...inServiceRes.data.records];
    } else if (activeTab.value === 'COMPLETED') {
      // 合并 COMPLETED（已完成待评价）与 EVALUATED（已评价），满足历史记录完整展示
      const [completedRes, evaluatedRes] = await Promise.all([
        pageOrdersApi({
          pageNum: 1,
          pageSize: 50,
          orderStatus: OrderStatus.COMPLETED,
          assignedToMe: true,
        }),
        pageOrdersApi({
          pageNum: 1,
          pageSize: 50,
          orderStatus: OrderStatus.EVALUATED,
          assignedToMe: true,
        }),
      ]);
      const dedupMap = new Map<number, OrderVO>();
      for (const item of [...completedRes.data.records, ...evaluatedRes.data.records]) {
        dedupMap.set(item.id, item);
      }
      taskList.value = Array.from(dedupMap.values()).sort((a, b) => {
        const timeA = a.updateTime || a.createTime || '';
        const timeB = b.updateTime || b.createTime || '';
        if (timeA !== timeB) return timeB.localeCompare(timeA);
        return b.id - a.id;
      });
    } else {
      const res = await pageOrdersApi({
        pageNum: 1,
        pageSize: 50,
        orderStatus: activeTab.value,
        assignedToMe: true,
      });
      taskList.value = res.data.records;
    }
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
    refreshing.value = false;
  }
}

async function handlePullRefresh() {
  await fetchTasks(true);
}

function tagType(status: string): 'primary' | 'success' | 'warning' | 'danger' | 'default' {
  if (status === OrderStatus.DISPATCHED) return 'warning';
  if (status === OrderStatus.ACCEPTED) return 'primary';
  if (status === OrderStatus.IN_SERVICE) return 'success';
  if (status === OrderStatus.PENDING_CONFIRM) return 'primary';
  if (status === OrderStatus.COMPLETED || status === OrderStatus.EVALUATED) return 'success';
  return 'default';
}

function goDetail(orderId: number) {
  router.push(`/staff/tasks/${orderId}`);
}

async function handleAccept(order: OrderVO) {
  if (acceptingOrderId.value === order.id) return;
  try {
    await openConfirmDialog({
      title: '确认接单',
      message: `确认接收老人「${order.elderName}」的「${order.serviceItemName}」上门服务任务吗？`,
      confirmButtonText: '确认接单',
      cancelButtonText: '暂不接单',
    });
  } catch {
    return;
  }
  acceptingOrderId.value = order.id;
  try {
    await acceptDispatchApi(order.id);
    showSuccessToast('接单成功，请按约定时间上门签到');
    activeTab.value = 'IN_SERVICE';
    await fetchTasks();
  } catch {
    // 统一由拦截器提示
  } finally {
    acceptingOrderId.value = null;
  }
}

function handlePhotoOversize() {
  showFailToast('单张照片不能超过 25MB，请重新拍摄或选择较小图片');
}

function openRejectPopup(order: OrderVO) {
  rejectTarget.value = order;
  rejectReason.value = '';
  rejectPopupVisible.value = true;
}

async function confirmReject() {
  if (!rejectTarget.value) return;
  const reason = rejectReason.value.trim();
  if (!reason) {
    showFailToast('请填写拒单原因');
    return;
  }
  rejectSubmitting.value = true;
  try {
    await rejectDispatchApi(rejectTarget.value.id, { rejectReason: reason });
    showSuccessToast('已拒单并退回社区重新派单');
    rejectPopupVisible.value = false;
    await fetchTasks();
  } catch {
    // 统一由拦截器提示
  } finally {
    rejectSubmitting.value = false;
  }
}

function requestCheckInLocation() {
  geoCoords.lng = undefined;
  geoCoords.lat = undefined;
  if (typeof window !== 'undefined' && !window.isSecureContext) {
    geoStatus.value = 'unavailable';
    geoErrorHint.value = '当前网络环境不支持定位，仍可拍照签到';
    return;
  }
  if (!navigator.geolocation) {
    geoStatus.value = 'unavailable';
    geoErrorHint.value = '当前浏览器不支持定位，仍可拍照签到';
    return;
  }
  geoStatus.value = 'locating';
  navigator.geolocation.getCurrentPosition(
    (pos) => {
      geoCoords.lng = Number(pos.coords.longitude.toFixed(7));
      geoCoords.lat = Number(pos.coords.latitude.toFixed(7));
      geoStatus.value = 'ok';
    },
    (err) => {
      geoCoords.lng = undefined;
      geoCoords.lat = undefined;
      geoStatus.value = 'unavailable';
      if (err.code === 1) {
        geoErrorHint.value = '未授予定位权限（可在系统设置中开启），仍可拍照签到';
      } else if (err.code === 3) {
        geoErrorHint.value = '定位超时，可点重新定位或直接拍照签到';
      } else {
        geoErrorHint.value = '未获取定位，仍可拍照签到';
      }
    },
    { enableHighAccuracy: true, timeout: 5000, maximumAge: 60000 },
  );
}

function openCheckInPopup(order: OrderVO) {
  if (order.categorySnapshot) return router.push(`/staff/tasks/${order.id}`);
  checkInTarget.value = order;
  uploaderFiles.value = [];
  checkInPhotoKey.value = '';
  checkInPopupVisible.value = true;
  requestCheckInLocation();
}

async function handlePhotoAfterRead(items: UploaderFileListItem | UploaderFileListItem[]) {
  const item = Array.isArray(items) ? items[0] : items;
  if (!item?.file) return;
  item.status = 'uploading';
  item.message = '压缩上传中...';
  checkInPhotoKey.value = '';

  let preparedFile: File;
  try {
    preparedFile = await compressCheckInPhoto(item.file);
  } catch (err) {
    item.status = 'failed';
    item.message = '格式不支持';
    showFailToast(err instanceof Error ? err.message : '照片处理失败，请重新拍摄');
    return;
  }

  try {
    const res = await uploadPhotoApi(preparedFile);
    checkInPhotoKey.value = res.data.fileKey;
    item.status = 'done';
    item.message = '';
  } catch {
    item.status = 'failed';
    item.message = '上传失败';
    checkInPhotoKey.value = '';
  }
}

function handlePhotoRemove() {
  checkInPhotoKey.value = '';
}

async function confirmCheckIn() {
  if (!checkInTarget.value) return;
  if (!checkInPhotoKey.value) {
    showFailToast('请上传签到照片');
    return;
  }
  checkInSubmitting.value = true;
  try {
    await checkInOrderApi(checkInTarget.value.id, {
      checkInPhotoKey: checkInPhotoKey.value,
      lng: geoCoords.lng,
      lat: geoCoords.lat,
    });
    showSuccessToast('上门签到成功，已进入服务中');
    checkInPopupVisible.value = false;
    await fetchTasks();
  } catch {
    // 统一由拦截器提示
  } finally {
    checkInSubmitting.value = false;
  }
}

function openSubmitPopup(order: OrderVO) {
  if (order.categorySnapshot) return router.push(`/staff/tasks/${order.id}`);
  submitTarget.value = order;
  submitForm.serviceSummary = '';
  submitForm.abnormalNote = '';
  submitPopupVisible.value = true;
}

async function confirmSubmitExecution() {
  if (submitSubmitting.value || !submitTarget.value) return;
  const summary = submitForm.serviceSummary.trim();
  if (summary.length < 10) {
    showFailToast('请填写不少于 10 个字的服务总结');
    return;
  }
  submitSubmitting.value = true;
  try {
    const res = await submitOrderExecutionApi(submitTarget.value.id, {
      serviceSummary: summary,
      abnormalNote: submitForm.abnormalNote.trim() || undefined,
    });
    const mins = res.data.serviceMinutes ?? 0;
    const durationText = mins < 1 ? '不足 1 分钟' : `约 ${mins} 分钟`;
    showSuccessToast(`完工记录已提交（${durationText}），待用户确认`);
    submitPopupVisible.value = false;
    activeTab.value = 'PENDING_CONFIRM';
    await fetchTasks();
  } catch {
    // 统一由拦截器提示
  } finally {
    submitSubmitting.value = false;
  }
}

onMounted(() => {
  void fetchTasks();
});
</script>

<template>
  <div class="staff-tasks-page">
    <van-tabs
      v-model:active="activeTab"
      :swipe-threshold="5"
      color="#0f766e"
      title-active-color="#0f5f59"
      class="tasks-tabs"
      @change="() => fetchTasks()"
    >
      <van-tab title="待接单" name="DISPATCHED" />
      <van-tab title="服务中" name="IN_SERVICE" />
      <van-tab title="待确认" name="PENDING_CONFIRM" />
      <van-tab title="已完成" name="COMPLETED" />
    </van-tabs>

    <van-pull-refresh v-model="refreshing" class="tasks-pull-refresh" @refresh="handlePullRefresh">
      <van-skeleton title :row="5" :loading="loading">
        <div v-if="taskList.length === 0" class="elder-card empty-card">
          <van-empty :description="emptyDescription">
            <template #image>
              <svg viewBox="0 0 120 100" width="96" height="80" fill="none" aria-hidden="true">
                <circle cx="60" cy="50" r="38" fill="#e7f1f0" />
                <rect x="38" y="28" width="44" height="48" rx="6" fill="#ffffff" stroke="#0f766e" stroke-width="2.5" />
                <path d="M50 48L57 55L71 41" stroke="#0f766e" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" />
              </svg>
            </template>
          </van-empty>
          <van-button plain type="primary" round @click="fetchTasks()">
            刷新列表
          </van-button>
        </div>

      <div v-else class="task-list">
        <article v-for="item in taskList" :key="item.id" class="elder-card task-card">
          <div class="card-head" @click="goDetail(item.id)">
            <span class="order-no">{{ item.orderNo }}</span>
            <van-tag :type="tagType(item.orderStatus)" size="medium">
              {{ OrderStatusLabelMap[item.orderStatus] ?? item.orderStatus }}
            </van-tag>
          </div>

          <div class="card-body" @click="goDetail(item.id)">
            <div class="service-title">{{ item.serviceItemName }}</div>
            <div class="meta-row">
              <span class="meta-label">服务老人</span>
              <span class="meta-value strong">{{ item.elderName }}</span>
            </div>
            <div class="meta-row">
              <span class="meta-label">预约时间</span>
              <span class="meta-value">
                {{ item.appointmentDate }} ·
                {{ ShiftSlotLabelMap[item.appointmentSlot] ?? item.appointmentSlot }}
              </span>
            </div>
            <div class="meta-row">
              <span class="meta-label">上门地址</span>
              <span class="meta-value">{{ item.serviceAddress }}</span>
            </div>
            <div class="meta-row">
              <span class="meta-label">联系电话</span>
              <a
                v-if="buildTelHref(item.contactPhone)"
                :href="buildTelHref(item.contactPhone)"
                class="inline-tel-link"
                @click.stop
              >
                <van-icon name="phone-o" size="16" aria-hidden="true" />
                <span>{{ item.contactPhone }}</span>
              </a>
              <span v-else class="meta-value">{{ item.contactPhone || '-' }}</span>
            </div>
            <div v-if="item.orderStatus === OrderStatus.EVALUATED" class="meta-row">
              <span class="meta-label">服务评价</span>
              <span class="meta-value strong">老人/家属已完成评价</span>
            </div>
          </div>

          <div class="card-actions">
            <van-button
              plain
              round
              class="task-btn"
              :class="{ 'is-wide': item.orderStatus === OrderStatus.DISPATCHED }"
              @click="goDetail(item.id)"
            >
              查看详情
            </van-button>

            <template v-if="item.orderStatus === OrderStatus.DISPATCHED">
              <van-button plain type="danger" round class="task-btn" @click="openRejectPopup(item)">
                拒单
              </van-button>
              <van-button
                type="primary"
                round
                class="task-btn"
                :loading="acceptingOrderId === item.id"
                @click="handleAccept(item)"
              >
                接单
              </van-button>
            </template>

            <van-button
              v-else-if="item.orderStatus === OrderStatus.ACCEPTED"
              type="primary"
              round
              class="task-btn"
              @click="goDetail(item.id)"
            >
              去出发
            </van-button>

            <van-button
              v-else-if="item.orderStatus === OrderStatus.IN_SERVICE"
              type="success"
              round
              class="task-btn"
              @click="openSubmitPopup(item)"
            >
              完工提交
            </van-button>
          </div>
        </article>
      </div>
    </van-skeleton>
    </van-pull-refresh>

    <!-- 拒单原因底部弹窗 -->
    <van-popup v-model:show="rejectPopupVisible" position="bottom" round closeable teleport="body" close-on-popstate>
      <div class="sheet-wrap">
        <h3 class="sheet-title">填写拒单原因</h3>
        <p v-if="rejectTarget" class="sheet-sub">
          {{ rejectTarget.orderNo }} · {{ rejectTarget.elderName }}（{{ rejectTarget.serviceItemName }}）
        </p>
        <textarea
          v-model="rejectReason"
          rows="3"
          maxlength="255"
          placeholder="请输入拒单原因，提交后将退回社区重新派单"
          class="sheet-textarea"
        />
        <div class="sheet-actions">
          <van-button block round @click="rejectPopupVisible = false">取消</van-button>
          <van-button
            type="danger"
            block
            round
            :loading="rejectSubmitting"
            @click="confirmReject"
          >
            确认拒单
          </van-button>
        </div>
      </div>
    </van-popup>

    <!-- 上门签到凭证底部弹窗（拍照必填 + 5秒定位可选） -->
    <van-popup v-model:show="checkInPopupVisible" position="bottom" round closeable teleport="body" close-on-popstate>
      <div class="sheet-wrap">
        <h3 class="sheet-title">上门签到凭证</h3>
        <p v-if="checkInTarget" class="sheet-sub">
          {{ checkInTarget.orderNo }} · {{ checkInTarget.elderName }}（{{ checkInTarget.serviceAddress }}）
        </p>

        <div class="proof-block">
          <label class="field-label">现场签到照片（支持拍照或相册选取，自动压缩上传）</label>
          <van-uploader
            v-model="uploaderFiles"
            :max-count="1"
            :max-size="25 * 1024 * 1024"
            accept="image/*"
            :after-read="handlePhotoAfterRead"
            @oversize="handlePhotoOversize"
            @delete="handlePhotoRemove"
          />
        </div>

        <div class="geo-status-bar">
          <span v-if="geoStatus === 'locating'" class="geo-text">正在定位…</span>
          <span v-else-if="geoStatus === 'ok'" class="geo-text ok">
            已获取定位：{{ geoCoords.lng }}, {{ geoCoords.lat }}
          </span>
          <span v-else class="geo-text warn">
            {{ geoErrorHint }}
          </span>
          <van-button plain size="small" round @click="requestCheckInLocation">重新定位</van-button>
        </div>

        <div class="sheet-actions">
          <van-button block round @click="checkInPopupVisible = false">取消</van-button>
          <van-button
            type="primary"
            block
            round
            :loading="checkInSubmitting"
            :disabled="!checkInPhotoKey"
            @click="confirmCheckIn"
          >
            确认上门签到
          </van-button>
        </div>
      </div>
    </van-popup>

    <!-- 完工提交底部弹窗 -->
    <van-popup v-model:show="submitPopupVisible" position="bottom" round closeable teleport="body" close-on-popstate>
      <div class="sheet-wrap">
        <h3 class="sheet-title">提交服务完工总结</h3>
        <p v-if="submitTarget" class="sheet-sub">
          {{ submitTarget.orderNo }} · {{ submitTarget.elderName }}（{{ submitTarget.serviceItemName }}）
        </p>
        <label class="field-label">服务总结（必填，不少于 10 个字）</label>
        <textarea
          v-model="submitForm.serviceSummary"
          rows="4"
          maxlength="1000"
          placeholder="请如实记录服务内容、照护细节与老人当前状态"
          class="sheet-textarea"
        />
        <label class="field-label">异常说明（选填）</label>
        <textarea
          v-model="submitForm.abnormalNote"
          rows="2"
          maxlength="500"
          placeholder="如发现居家安全隐患或身体异常请备注"
          class="sheet-textarea"
        />
        <div class="sheet-actions">
          <van-button block round @click="submitPopupVisible = false">取消</van-button>
          <van-button
            type="primary"
            block
            round
            :loading="submitSubmitting"
            @click="confirmSubmitExecution"
          >
            确认完工提交
          </van-button>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<style scoped>
.staff-tasks-page {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.tasks-tabs {
  position: sticky;
  top: calc(var(--mobile-content-pad, 0.9rem) * -1);
  z-index: 3;
  flex-shrink: 0;
  margin-inline: calc(var(--mobile-content-pad, 0.9rem) * -1);
  background: var(--elder-surface);
  border-bottom: 1px solid var(--elder-border);
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.04);
}

.tasks-tabs :deep(.van-tab) {
  padding: 0 6px;
  font-size: var(--elder-scale-small);
}

.tasks-pull-refresh {
  min-height: 55vh;
}

.empty-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding-bottom: 1.4rem;
}

.task-list {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.task-card {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding-bottom: 0.55rem;
  border-bottom: 1px solid #f1f5f9;
  cursor: pointer;
}

.order-no {
  font-size: var(--elder-scale-small);
  font-weight: 600;
  color: var(--elder-text-muted);
}

.card-body {
  display: flex;
  flex-direction: column;
  gap: 0.42rem;
  cursor: pointer;
}

.service-title {
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
  margin-bottom: 0.1rem;
}

.meta-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.75rem;
  font-size: var(--elder-scale-body);
}

.meta-label {
  color: var(--elder-text-secondary);
  flex-shrink: 0;
}

.meta-value {
  color: var(--elder-text-primary);
  text-align: right;
  word-break: break-word;
}

.meta-value.strong {
  font-weight: 700;
}

/* 操作区：两列等分；待接单时「查看详情」独占一行，拒单/接单并排，避免三按钮挤一行溢出 */
.card-actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.55rem;
  padding-top: 0.65rem;
  border-top: 1px dashed #e2e8f0;
}

.card-actions > .task-btn:only-child,
.card-actions > .task-btn.is-wide {
  grid-column: 1 / -1;
}

.task-btn {
  font-size: var(--elder-scale-body);
  font-weight: 600;
  white-space: nowrap;
}

.sheet-wrap {
  padding: 1.25rem 1rem 1.5rem;
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.sheet-title {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.sheet-sub {
  margin: 0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.field-label {
  font-size: var(--elder-scale-small);
  font-weight: 600;
  color: var(--elder-text-primary);
}

.sheet-textarea {
  width: 100%;
  padding: 0.7rem 0.8rem;
  border: 1.5px solid #cbd5e1;
  border-radius: 10px;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-primary);
  resize: vertical;
  box-sizing: border-box;
}

.sheet-actions {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0.65rem;
  margin-top: 0.25rem;
}

.proof-block {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.geo-status-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding: 0.55rem 0.75rem;
  border-radius: 10px;
  background-color: #f8fafc;
  font-size: var(--elder-scale-small);
}

.geo-text {
  color: var(--elder-text-secondary);
}

.geo-text.ok {
  color: #15803d;
  font-weight: 600;
}

.geo-text.warn {
  color: #b45309;
  font-weight: 600;
}

.inline-tel-link {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  padding: 0.1rem 0.55rem;
  border-radius: 999px;
  background: var(--elder-brand-soft);
  color: var(--elder-brand-text);
  font-weight: 700;
  text-decoration: none;
}
</style>
