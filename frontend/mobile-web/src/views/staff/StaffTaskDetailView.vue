<script setup lang="ts">
import CommunityHelp from '@/components/CommunityHelp.vue';
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  showFailToast,
  showImagePreview,
  showSuccessToast,
  type UploaderFileListItem,
} from 'vant';
import {
  ExecStatusLabelMap,
  OrderStatus,
  OrderStatusLabelMap,
  ShiftSlotLabelMap,
  formatDateTime,
  sanitizeTel,
  type ExecutionRecordVO,
  type OrderDetailVO,
} from '@shared/index';
import { fetchAuthorizedFileBlobUrl, uploadPhotoApi } from '@/api/file';
import {
  acceptDispatchApi,
  checkInOrderApi,
  departOrderApi,
  getOrderDetailApi,
  getOrderExecutionApi,
  rejectDispatchApi,
  submitOrderExecutionApi,
} from '@/api/order';
import { openConfirmDialog } from '@/utils/dialog';
import { compressCheckInPhoto } from '@/utils/imageCompress';

const route = useRoute();
const router = useRouter();

const loading = ref(false);
const detail = ref<OrderDetailVO | null>(null);
const execution = ref<ExecutionRecordVO | null>(null);
const photoBlobUrl = ref('');

const checkInPopupVisible = ref(false);
const checkInSubmitting = ref(false);
const acceptSubmitting = ref(false);
const departSubmitting = ref(false);
const departGeoHint = ref('');
const uploaderFiles = ref<UploaderFileListItem[]>([]);
const checkInPhotoKey = ref('');
const privateVisit = computed(() => ['BATH', 'ESCORT'].includes(detail.value?.categorySnapshot ?? ''));
const arrived = ref(false);
const requirements = computed<Record<string, string>>(() => {
  const raw = detail.value?.serviceDetails;
  if (!raw) return {};
  try {
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === 'object' ? (parsed as Record<string, string>) : {};
  } catch {
    return {};
  }
});
const requirementTaskList = computed(() =>
  (requirements.value.tasks || '')
    .split('、')
    .map((item) => item.trim())
    .filter(Boolean),
);
const completedTasks = ref<string[]>([]);
const geoStatus = ref<'idle' | 'locating' | 'ok' | 'unavailable'>('idle');
const geoErrorHint = ref('未获取定位，仍可拍照签到');
const geoCoords = reactive<{ lng?: number; lat?: number }>({
  lng: undefined,
  lat: undefined,
});

const rejectPopupVisible = ref(false);
const rejectSubmitting = ref(false);
const rejectReason = ref('');

const submitPopupVisible = ref(false);
const submitSubmitting = ref(false);
const submitForm = reactive({
  serviceSummary: '',
  abnormalNote: '',
  careAdvice: '',
});

const orderId = computed(() => {
  const num = Number(route.params.id);
  return Number.isFinite(num) && num > 0 ? num : 0;
});

const telHref = computed(() => {
  const clean = sanitizeTel(detail.value?.contactPhone);
  return clean ? `tel:${clean}` : '';
});

let photoFetchSeq = 0;
let isUnmounted = false;

function formatHm(dateTime?: string | null): string {
  if (!dateTime) return '';
  const match = dateTime.match(/(\d{2}:\d{2})/);
  return match ? match[1] : dateTime;
}

const departTimeHm = computed(() => formatHm(detail.value?.departTime));
const arriveTimeHm = computed(() => formatHm(detail.value?.checkInTime || execution.value?.checkInTime));

const arrivalSummaryText = computed(() => {
  if (!arriveTimeHm.value) return '';
  const mins = detail.value?.travelMinutes;
  if (mins !== null && mins !== undefined) {
    return `已到达 ${arriveTimeHm.value} · 路程 ${mins} 分钟`;
  }
  return `已到达 ${arriveTimeHm.value}`;
});

// 仅采集出发单次工作节点坐标，不做后台持续定位或轨迹记录
function getOneShotLocation(): Promise<{ lng?: number; lat?: number; ok: boolean }> {
  return new Promise((resolve) => {
    if (!navigator.geolocation) {
      resolve({ ok: false });
      return;
    }
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        resolve({
          lng: Number(pos.coords.longitude.toFixed(7)),
          lat: Number(pos.coords.latitude.toFixed(7)),
          ok: true,
        });
      },
      () => resolve({ ok: false }),
      { enableHighAccuracy: true, timeout: 5000, maximumAge: 60000 },
    );
  });
}

async function handleDepart() {
  if (!detail.value || detail.value.departTime) return;
  departSubmitting.value = true;
  departGeoHint.value = '';
  try {
    const geo = await getOneShotLocation();
    const payload = geo.ok ? { lng: geo.lng, lat: geo.lat } : {};
    const res = await departOrderApi(detail.value.id, payload);
    detail.value.departTime = res.data.departTime;
    if (!geo.ok) {
      departGeoHint.value = '未获取位置，仅记录时间';
      showSuccessToast('已记录出发（未获取位置，仅记录时间）');
    } else {
      showSuccessToast('已记录出发时间与位置');
    }
    await loadDetail();
  } catch {
    // 统一由拦截器提示
  } finally {
    departSubmitting.value = false;
  }
}

const timelineActiveStep = computed(() => {
  const hasDepart = Boolean(detail.value?.departTime);
  if (!execution.value) return hasDepart ? 0 : -1;
  const offset = hasDepart ? 1 : 0;
  if (execution.value.confirmedAt) return 2 + offset;
  if (execution.value.checkOutTime) return 1 + offset;
  return offset;
});

function revokePhotoBlob() {
  if (photoBlobUrl.value) {
    URL.revokeObjectURL(photoBlobUrl.value);
    photoBlobUrl.value = '';
  }
}

async function loadCheckInPhoto(photoUrlOrKey: string | null | undefined, seq: number) {
  revokePhotoBlob();
  if (!photoUrlOrKey) return;
  try {
    const objUrl = await fetchAuthorizedFileBlobUrl(photoUrlOrKey);
    if (isUnmounted || seq !== photoFetchSeq) {
      URL.revokeObjectURL(objUrl);
      return;
    }
    photoBlobUrl.value = objUrl;
  } catch {
    photoBlobUrl.value = '';
  }
}

function previewCheckInPhoto() {
  if (photoBlobUrl.value) {
    showImagePreview([photoBlobUrl.value]);
  }
}

async function loadDetail() {
  if (!orderId.value) return;
  const seq = ++photoFetchSeq;
  loading.value = true;
  try {
    const [detailRes, execRes] = await Promise.all([
      getOrderDetailApi(orderId.value),
      getOrderExecutionApi(orderId.value),
    ]);
    if (isUnmounted || seq !== photoFetchSeq) return;
    detail.value = detailRes.data;
    execution.value = execRes.data;
    if(detailRes.data.orderStatus==='IN_SERVICE') await loadCheckInPhoto(execRes.data?.checkInPhotoUrl || execRes.data?.checkInPhotoKey, seq);
    else revokePhotoBlob();
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
  }
}

async function handleAccept() {
  if (!detail.value || acceptSubmitting.value) return;
  try {
    await openConfirmDialog({
      title: '确认接单',
      message: `确认接收订单「${detail.value.orderNo}」的上门服务任务吗？`,
      confirmButtonText: '确认接单',
      cancelButtonText: '取消',
    });
  } catch {
    return;
  }
  acceptSubmitting.value = true;
  try {
    await acceptDispatchApi(detail.value.id);
    showSuccessToast('已确认接单');
    await loadDetail();
  } catch {
    // 统一由拦截器提示
  } finally {
    acceptSubmitting.value = false;
  }
}

function openRejectPopup() {
  rejectReason.value = '';
  rejectPopupVisible.value = true;
}

function openSubmitPopup() {
  submitForm.serviceSummary = '';
  submitForm.abnormalNote = '';
  submitForm.careAdvice = '';
  completedTasks.value = [];
  submitPopupVisible.value = true;
}

function handlePhotoOversize() {
  showFailToast('单张照片不能超过 25MB，请重新拍摄或选择较小图片');
}

async function confirmReject() {
  if (!detail.value) return;
  const reason = rejectReason.value.trim();
  if (!reason) {
    showFailToast('请填写拒单原因');
    return;
  }
  rejectSubmitting.value = true;
  try {
    await rejectDispatchApi(detail.value.id, { rejectReason: reason });
    showSuccessToast('已拒单并退回派单队列');
    rejectPopupVisible.value = false;
    await router.replace('/staff/tasks');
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

function openCheckInPopup() {
  if (!detail.value?.departTime) {
    showFailToast('请先点击「我已出发」后再上门签到');
    return;
  }
  arrived.value = false;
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

async function confirmCheckIn() {
  if (checkInSubmitting.value || !detail.value) return;
  if (!privateVisit.value && !checkInPhotoKey.value) {
    showFailToast('请上传签到照片');
    return;
  }
  checkInSubmitting.value = true;
  try {
    await checkInOrderApi(detail.value.id, {
      checkInPhotoKey: checkInPhotoKey.value, arrivalConfirmed: arrived.value,
      lng: geoCoords.lng,
      lat: geoCoords.lat,
    });
    showSuccessToast('上门签到成功');
    checkInPopupVisible.value = false;
    await loadDetail();
  } catch {
    // 统一由拦截器提示
  } finally {
    checkInSubmitting.value = false;
  }
}

async function confirmSubmitExecution() {
  if (submitSubmitting.value || !detail.value) return;
  const summary = submitForm.serviceSummary.trim();
  if (summary.length < 10) {
    showFailToast('请填写不少于 10 个字的服务总结');
    return;
  }
  submitSubmitting.value = true;
  try {
    const res = await submitOrderExecutionApi(detail.value.id, {
      serviceSummary: summary, completedTasks:completedTasks.value,
      careAdvice: submitForm.careAdvice.trim() || undefined,
      abnormalNote: submitForm.abnormalNote.trim() || undefined,
    });
    const mins = res.data.serviceMinutes ?? 0;
    const durationText = mins < 1 ? '不足 1 分钟' : `约 ${mins} 分钟`;
    showSuccessToast(`完工记录已提交（${durationText}），待用户确认`);
    submitPopupVisible.value = false;
    await loadDetail();
  } catch {
    // 统一由拦截器提示
  } finally {
    submitSubmitting.value = false;
  }
}

watch(orderId, () => {
  loadDetail();
});

onMounted(loadDetail);
onBeforeUnmount(() => {
  isUnmounted = true;
  photoFetchSeq++;
  revokePhotoBlob();
});
</script>

<template>
  <div class="staff-detail-page">
    <van-skeleton title :row="6" :loading="loading">
      <template v-if="detail">
        <section class="status-banner">
          <div class="status-label">当前任务状态</div>
          <div class="status-value">
            {{ OrderStatusLabelMap[detail.orderStatus] ?? detail.orderStatus }}
          </div>
          <div class="status-no">订单编号：{{ detail.orderNo }}</div>
        </section>

        <!-- 老人与上门地址（支持点击拨号） -->
        <section class="elder-card info-card">
          <p v-if="requirements.tasks">服务需求 · {{Object.values(requirements).filter(Boolean).join(' · ')}}</p>
          <h2 class="elder-section-heading card-heading">老人信息与上门地址</h2>
          <div class="kv-row">
            <span class="kv-key">服务老人</span>
            <span class="kv-val strong">{{ detail.elderName }}</span>
          </div>
          <div class="kv-row">
            <span class="kv-key">所属社区</span>
            <span class="kv-val">{{ detail.communityName }}</span>
          </div>
          <div class="kv-row">
            <span class="kv-key">联系电话</span>
            <a v-if="telHref" :href="telHref" class="phone-call-link touch-target">
              <van-icon name="phone-o" size="18" />
              <span>{{ detail.contactPhone }}</span>
            </a>
            <span v-else class="kv-val">-</span>
          </div>
          <div class="kv-row">
            <span class="kv-key">上门地址</span>
            <span class="kv-val">{{ detail.serviceAddress }}</span>
          </div>
          <div class="kv-row">
            <span class="kv-key">服务项目</span>
            <span class="kv-val strong">{{ detail.serviceItemName }}</span>
          </div>
          <div class="kv-row">
            <span class="kv-key">预约时间</span>
            <span class="kv-val">
              {{ detail.appointmentDate }} ·
              {{ ShiftSlotLabelMap[detail.appointmentSlot] ?? detail.appointmentSlot }}
            </span>
          </div>
          <div v-if="detail.remark" class="kv-row">
            <span class="kv-key">预约备注</span>
            <span class="kv-val">{{ detail.remark }}</span>
          </div>
        </section>

        <!-- 执行记录时间线 -->
        <section class="elder-card info-card">
          <div class="timeline-head">
            <h2 class="elder-section-heading card-heading" style="margin: 0">执行记录时间线</h2>
            <van-tag v-if="execution" type="primary" plain size="medium">
              {{ ExecStatusLabelMap[execution.execStatus] ?? execution.execStatus }}
            </van-tag>
          </div>

          <van-empty
            v-if="!execution && !detail.departTime"
            description="暂无服务进度"
          >
            <template #image>
              <svg viewBox="0 0 120 100" width="96" height="80" fill="none" aria-hidden="true">
                <circle cx="60" cy="50" r="38" fill="#e7f1f0" />
                <circle cx="60" cy="50" r="20" fill="#ffffff" stroke="#0f766e" stroke-width="2.5" />
                <path d="M60 39V51L68 56" stroke="#0f766e" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round" />
              </svg>
            </template>
          </van-empty>

          <template v-else>
            <div v-if="arrivalSummaryText" class="arrival-summary-pill">
              <van-icon name="checked" />
              <span>{{ arrivalSummaryText }}</span>
            </div>

            <van-steps
              direction="vertical"
              :active="timelineActiveStep"
              active-color="#0f766e"
            >
              <van-step v-if="detail.departTime">
                <div class="step-title">已出发</div>
                <div class="step-time">{{ formatDateTime(detail.departTime) }}</div>
                <div class="step-desc">已通知老人与已绑定家属留意上门服务</div>
              </van-step>

              <van-step v-if="execution">
                <div class="step-title">上门签到（已到达）</div>
                <div class="step-time">{{ formatDateTime(execution.checkInTime) }}</div>
                <div v-if="execution.arrivalConfirmed" class="step-time">已确认到场 · 免拍照</div>
                <div class="step-desc">执行人员：{{ execution.staffName }}</div>
                <div
                  v-if="detail.travelMinutes !== null && detail.travelMinutes !== undefined"
                  class="step-desc"
                >
                  路程耗时：<strong>{{ detail.travelMinutes }} 分钟</strong>
                </div>
                <div
                  v-if="execution.checkInLng !== null && execution.checkInLng !== undefined && execution.checkInLat !== null && execution.checkInLat !== undefined"
                  class="step-desc"
                >
                  签到定位：{{ execution.checkInLng }}, {{ execution.checkInLat }}
                </div>
                <div v-if="photoBlobUrl" class="photo-preview-wrap">
                  <van-image
                    :src="photoBlobUrl"
                    width="120"
                    height="120"
                    fit="cover"
                    radius="10"
                    class="proof-thumb"
                    @click="previewCheckInPhoto"
                  />
                  <span class="photo-hint">点击查看大图</span>
                </div>
              </van-step>

              <van-step v-if="execution">
                <div class="step-title">完工提交</div>
                <div class="step-time">
                  {{
                    execution.checkOutTime
                      ? formatDateTime(execution.checkOutTime)
                      : '服务进行中，尚未完工提交'
                  }}
                </div>
                <div v-if="execution.serviceMinutes !== null && execution.serviceMinutes !== undefined" class="step-desc">
                  服务时长：<strong>{{ execution.serviceMinutes < 1 ? '不足 1 分钟' : `${execution.serviceMinutes} 分钟` }}</strong>
                </div>
                <div v-if="execution.serviceSummary" class="step-note">
                  服务总结：{{ execution.serviceSummary }}
                </div>
                <div v-if="execution.careAdvice" class="step-note">
                  后续注意事项：{{ execution.careAdvice }}
                </div>
                <div v-if="execution.abnormalNote" class="step-note warn">
                  异常说明：{{ execution.abnormalNote }}
                </div>
              </van-step>

              <van-step v-if="execution?.confirmedAt">
                <div class="step-title">用户确认完成</div>
                <div class="step-time">{{ formatDateTime(execution.confirmedAt) }}</div>
                <div v-if="execution.confirmedByName" class="step-desc">
                  确认人：{{ execution.confirmedByName }}
                </div>
              </van-step>
            </van-steps>
          </template>
        </section>

        <!-- 底部操作区 -->
        <CommunityHelp v-if="['ACCEPTED', 'IN_SERVICE'].includes(detail.orderStatus)" :community-id="detail.communityId" worker />
        <div class="bottom-actions">
          <template v-if="detail.orderStatus === OrderStatus.DISPATCHED">
            <van-button
              type="primary"
              size="large"
              block
              round
              :loading="acceptSubmitting"
              @click="handleAccept"
            >
              确认接单
            </van-button>
            <van-button
              plain
              type="danger"
              size="large"
              block
              round
              @click="openRejectPopup"
            >
              拒单退回
            </van-button>
          </template>

          <template v-else-if="detail.orderStatus === OrderStatus.ACCEPTED">
            <van-button
              v-if="!detail.departTime"
              type="primary"
              size="large"
              block
              round
              class="depart-primary-btn"
              :loading="departSubmitting"
              @click="handleDepart"
            >
              我已出发
            </van-button>
            <van-button
              v-else
              type="default"
              size="large"
              block
              round
              disabled
              class="depart-primary-btn is-departed"
            >
              已出发 {{ departTimeHm }}
            </van-button>
            <div v-if="departGeoHint" class="depart-geo-hint">{{ departGeoHint }}</div>

            <van-button
              :type="detail.departTime ? 'primary' : 'default'"
              :plain="!detail.departTime"
              :disabled="!detail.departTime"
              size="large"
              block
              round
              @click="openCheckInPopup"
            >
              {{ detail.departTime ? '上门签到' : '请先点击「我已出发」后再签到' }}
            </van-button>
          </template>

          <van-button
            v-else-if="detail.orderStatus === OrderStatus.IN_SERVICE"
            type="success"
            size="large"
            block
            round
            @click="openSubmitPopup"
          >
            完工提交
          </van-button>

          <van-button plain type="primary" size="large" block round @click="router.push('/staff/tasks')">
            返回我的待服务
          </van-button>
        </div>
      </template>

      <div v-else class="elder-card empty-detail-card">
        <van-empty description="任务不存在或已失效" />
        <van-button type="primary" size="large" block round @click="router.push('/staff/tasks')">
          返回我的待服务
        </van-button>
      </div>
    </van-skeleton>

    <van-popup v-model:show="checkInPopupVisible" position="bottom" round closeable teleport="body" close-on-popstate>
      <div class="sheet-wrap">
        <h3 class="sheet-title">上门签到凭证</h3>
        <label v-if="privateVisit" class="check-row touch-target">
          <input v-model="arrived" type="checkbox" />
          <span>我已到达约定地点，本次服务免拍照</span>
        </label>
        <div v-else class="proof-block">
          <span class="proof-label">现场照片（支持直接拍照或相册选取，自动压缩上传）</span>
          <van-uploader
            v-model="uploaderFiles"
            :max-count="1"
            :max-size="25 * 1024 * 1024"
            accept="image/*"
            :after-read="handlePhotoAfterRead"
            @oversize="handlePhotoOversize"
            @delete="checkInPhotoKey = ''"
          />
        </div>
        <div class="geo-status-bar">
          <span v-if="geoStatus === 'locating'" class="geo-text">正在定位…</span>
          <span v-else-if="geoStatus === 'ok'" class="geo-text ok">
            已获取定位：{{ geoCoords.lng }}, {{ geoCoords.lat }}
          </span>
          <span v-else class="geo-text warn">{{ geoErrorHint }}</span>
          <van-button plain size="small" round @click="requestCheckInLocation">重新定位</van-button>
        </div>
        <div class="sheet-actions">
          <van-button block round @click="checkInPopupVisible = false">取消</van-button>
          <van-button
            type="primary"
            block
            round
            :loading="checkInSubmitting"
            :disabled="privateVisit ? !arrived : !checkInPhotoKey"
            @click="confirmCheckIn"
          >
            确认上门签到
          </van-button>
        </div>
      </div>
    </van-popup>

    <van-popup v-model:show="rejectPopupVisible" position="bottom" round closeable teleport="body" close-on-popstate>
      <div class="sheet-wrap">
        <h3 class="sheet-title">填写拒单原因</h3>
        <textarea
          v-model="rejectReason"
          rows="3"
          maxlength="255"
          placeholder="请输入拒单原因"
          class="sheet-textarea"
        />
        <div class="sheet-actions">
          <van-button block round @click="rejectPopupVisible = false">取消</van-button>
          <van-button type="danger" block round :loading="rejectSubmitting" @click="confirmReject">
            确认拒单
          </van-button>
        </div>
      </div>
    </van-popup>

    <van-popup v-model:show="submitPopupVisible" position="bottom" round closeable teleport="body" close-on-popstate>
      <div class="sheet-wrap">
        <h3 class="sheet-title">提交服务完工总结</h3>
        <div v-if="requirementTaskList.length" class="check-task-list">
          <label
            v-for="task in requirementTaskList"
            :key="task"
            class="check-row touch-target"
            :class="{ 'is-checked': completedTasks.includes(task) }"
          >
            <input v-model="completedTasks" type="checkbox" :value="task" />
            <span>{{ task }}</span>
          </label>
        </div>
        <textarea
          v-model="submitForm.serviceSummary"
          rows="4"
          maxlength="1000"
          placeholder="请如实记录服务过程与老人状态（至少 10 个字）"
          class="sheet-textarea"
        />
        <textarea
          v-model="submitForm.abnormalNote"
          rows="2"
          maxlength="500"
          placeholder="选填：异常情况备注"
          class="sheet-textarea"
        />
        <p class="sheet-tip">填写异常后会通知社区跟进。异常与注意事项将展示给老人及已绑定家属。</p>
        <textarea
          v-model="submitForm.careAdvice"
          rows="2"
          maxlength="500"
          placeholder="选填：后续照护注意事项"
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
.staff-detail-page {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.status-banner {
  padding: 1.15rem 1.2rem;
  border-radius: 16px;
  background: var(--elder-hero-gradient);
  color: #ffffff;
}

.status-label {
  font-size: var(--elder-scale-small);
  opacity: 0.88;
}

.status-value {
  margin-top: 0.2rem;
  font-size: var(--elder-scale-hero);
  font-weight: 700;
}

.status-no {
  margin-top: 0.45rem;
  font-size: var(--elder-scale-small);
  opacity: 0.9;
}

.info-card {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.card-heading {
  margin: 0 0 0.25rem;
}

.timeline-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 0.25rem;
}

.kv-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.25rem 0.8rem;
  font-size: var(--elder-scale-body);
}

.kv-key {
  color: var(--elder-text-secondary);
  flex-shrink: 0;
}

.kv-val {
  color: var(--elder-text-primary);
  text-align: right;
  word-break: break-word;
}

.kv-val.strong {
  font-weight: 700;
}

.phone-call-link {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.2rem 0.65rem;
  border-radius: 999px;
  background-color: var(--elder-brand-soft);
  color: var(--elder-brand-text);
  font-weight: 700;
  text-decoration: none;
}

.step-title {
  font-size: var(--elder-scale-body);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.step-time {
  margin-top: 0.15rem;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.step-desc {
  margin-top: 0.25rem;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-primary);
}

.step-note {
  margin-top: 0.35rem;
  padding: 0.55rem 0.7rem;
  border-radius: 8px;
  background-color: #f8fafc;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-primary);
  line-height: 1.5;
}

.step-note.warn {
  background-color: #fef2f2;
  color: #991b1b;
}

.bottom-actions {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.sheet-wrap {
  max-height: 85vh;
  overflow-y: auto;
  padding: 1.25rem 1rem 1.5rem;
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.sheet-tip {
  margin: 0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.sheet-title {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.sheet-textarea {
  width: 100%;
  padding: 0.7rem 0.8rem;
  border: 1.5px solid #cbd5e1;
  border-radius: 10px;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-primary);
  box-sizing: border-box;
}

.sheet-actions {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0.65rem;
}

.photo-preview-wrap {
  margin-top: 0.5rem;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.3rem;
}

.proof-thumb {
  cursor: pointer;
  border: 1px solid var(--elder-border);
}

.photo-hint {
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.proof-block {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.proof-label {
  font-size: var(--elder-scale-small);
  font-weight: 600;
  color: var(--elder-text-primary);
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

.depart-primary-btn {
  height: var(--van-button-large-height);
  font-size: var(--elder-scale-body);
  font-weight: 700;
}

.depart-primary-btn.is-departed {
  background-color: #f0fdfa;
  border-color: #99f6e4;
  color: var(--elder-brand-text);
  opacity: 1;
}

.depart-geo-hint {
  text-align: center;
  font-size: var(--elder-scale-small);
  color: #b45309;
}

.arrival-summary-pill {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  padding: 0.45rem 0.75rem;
  border-radius: 10px;
  background-color: #f0fdfa;
  border: 1px solid #99f6e4;
  color: var(--elder-brand-text);
  font-size: var(--elder-scale-small);
  font-weight: 600;
}

.check-task-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.5rem;
}

.check-row {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.65rem 0.8rem;
  border-radius: 10px;
  border: 1.5px solid var(--elder-border);
  background: #ffffff;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-primary);
  cursor: pointer;
}

.check-row.is-checked {
  border-color: var(--elder-brand);
  background: var(--elder-brand-soft);
  color: var(--elder-brand-text);
  font-weight: 600;
}

.check-row input[type='checkbox'] {
  width: 20px;
  height: 20px;
  flex-shrink: 0;
  margin: 0;
}
</style>
