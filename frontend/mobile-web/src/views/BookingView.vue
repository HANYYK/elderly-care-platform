<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { forms, submissionId } from '@/serviceForms';
import { showFailToast, showSuccessToast } from 'vant';
import {
  FamilyRelationTypeLabelMap,
  ServiceCategoryLabelMap,
  type ElderProfileVO,
  type FamilyRelationVO,
  type ServiceItemVO,
  type ShiftSlot,
} from '@shared/index';
import { listMyFamilyBindingsApi } from '@/api/familyBinding';
import { createOrderApi, listBookableEldersApi } from '@/api/order';
import { listServiceItemsApi } from '@/api/service';
import { dismissKeyboard } from '@/composables/useMobileViewport';
import { useMobileAuthStore } from '@/stores/auth';
import { openConfirmDialog } from '@/utils/dialog';
import { safeGetItem, safeSetItem } from '@/utils/storage';

const route = useRoute();
const router = useRouter();
const authStore = useMobileAuthStore();

function toDateString(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

function formatDate(offsetDays = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return toDateString(d);
}

function formatChipDate(dateStr: string): string {
  const parts = dateStr.split('-');
  if (parts.length !== 3) return dateStr;
  return `${parts[1]}月${parts[2]}日`;
}

const todayStr = formatDate(0);
const tomorrowStr = formatDate(1);
const dayAfterStr = formatDate(2);
const minCalendarDate = new Date();

const SLOT_OPTIONS: { code: ShiftSlot; label: string; timeText: string }[] = [
  { code: 'MORNING', label: '上午', timeText: '08:00 - 12:00' },
  { code: 'AFTERNOON', label: '下午', timeText: '13:30 - 17:30' },
  { code: 'EVENING', label: '晚间', timeText: '18:00 - 21:00' },
];

const loading = ref(true);
const loadFailed = ref(false);
const elderUnavailable = ref(false);
const servicesFailed = ref(false);
const servicesLoading = ref(false);
const submitting = ref(false);
const elders = ref<ElderProfileVO[]>([]);
const bindings = ref<FamilyRelationVO[]>([]);
const services = ref<ServiceItemVO[]>([]);
const servicePickerOpen = ref(false);
const elderPickerOpen = ref(false);
const calendarOpen = ref(false);
const timePickerOpen = ref(false);
const activeTimeFieldKey = ref('');
const timePickerValue = ref<string[]>(['09', '00']);

const isFamilyPort = computed(() => authStore.isFamilyPort);
const lastElderStorageKey = computed(
  () => `yilin_family_last_elder_${authStore.user?.id ?? 'anon'}`,
);

const elderRelationMap = computed(() => {
  const map = new Map<number, string>();
  for (const b of bindings.value) {
    if (b.bindStatus === 'APPROVED') {
      map.set(b.elderId, FamilyRelationTypeLabelMap[b.relationType] ?? b.relationType);
    }
  }
  return map;
});

const form = reactive({
  elderId: 0,
  serviceItemId: 0,
  appointmentDate: tomorrowStr,
  appointmentSlot: 'MORNING' as ShiftSlot,
  serviceAddress: '',
  contactPhone: '',
  remark: '',
});

const selectedElder = computed(
  () => elders.value.find((e) => e.id === form.elderId) ?? null,
);
const selectedElderRelation = computed(() =>
  selectedElder.value ? elderRelationMap.value.get(selectedElder.value.id) ?? '' : '',
);

const availableServices = computed(() => {
  if (!selectedElder.value) return services.value;
  const commId = selectedElder.value.communityId;
  return services.value.filter((s) => s.communityId === null || s.communityId === commId);
});

const selectedService = computed(
  () => availableServices.value.find((s) => s.id === form.serviceItemId) ?? null,
);

const isCustomDate = computed(
  () =>
    form.appointmentDate !== todayStr &&
    form.appointmentDate !== tomorrowStr &&
    form.appointmentDate !== dayAfterStr,
);

const defaultCalendarDate = computed(() => {
  const [y, m, d] = form.appointmentDate.split('-').map(Number);
  if (y && m && d) {
    return new Date(y, m - 1, d);
  }
  return new Date();
});

async function openTimePicker(fieldKey: string) {
  await dismissKeyboard();
  activeTimeFieldKey.value = fieldKey;
  const current = extra.value[fieldKey] || '';
  const match = current.match(/^(\d{2}):(\d{2})$/);
  timePickerValue.value = match ? [match[1], match[2]] : ['09', '00'];
  timePickerOpen.value = true;
}

function onTimePickerConfirm(payload: { selectedValues: string[] }) {
  const [hour = '09', minute = '00'] = payload.selectedValues;
  if (activeTimeFieldKey.value) {
    extra.value[activeTimeFieldKey.value] = `${hour}:${minute}`;
  }
  timePickerOpen.value = false;
}

function clearTimeField(fieldKey: string) {
  extra.value[fieldKey] = '';
}

function onCalendarConfirm(value: Date | Date[]) {
  const picked = Array.isArray(value) ? value[0] : value;
  if (picked) {
    form.appointmentDate = toDateString(picked);
  }
  calendarOpen.value = false;
}

let serviceReqSeq = 0;

async function loadServicesForElder(elderId?: number, preferredId = form.serviceItemId) {
  const seq = ++serviceReqSeq;
  servicesLoading.value = true;
  servicesFailed.value = false;
  services.value = [];
  form.serviceItemId = 0;
  try {
    const res = await listServiceItemsApi(elderId ? { elderId } : undefined);
    if (seq !== serviceReqSeq) return;
    services.value = res.data;
    if (availableServices.value.some(s => s.id === preferredId)) {
      form.serviceItemId = preferredId;
    } else if (!preferredId) {
      form.serviceItemId = availableServices.value[0]?.id ?? 0;
    }
  } catch {
    if (seq === serviceReqSeq) servicesFailed.value = true;
  } finally {
    if (seq === serviceReqSeq) servicesLoading.value = false;
  }
}

async function selectElder(elder: ElderProfileVO, preferredId = form.serviceItemId) {
  if (elder.id === form.elderId) return;
  form.elderId = elder.id;
  form.serviceAddress = elder.address || '';
  form.contactPhone = authStore.user?.phone || elder.phone || '';
  form.remark = '';
  if (isFamilyPort.value) {
    safeSetItem(lastElderStorageKey.value, String(elder.id));
  }
  await loadServicesForElder(elder.id, preferredId);
}

function chooseElder(elder: ElderProfileVO) {
  elderPickerOpen.value = false;
  void selectElder(elder);
}

function chooseService(item: ServiceItemVO) {
  form.serviceItemId = item.id;
  servicePickerOpen.value = false;
}

function pickInitialElder(): ElderProfileVO | null {
  if (elders.value.length === 0) return null;
  if (!isFamilyPort.value) {
    return elders.value[0];
  }
  const queryElderId = Number(route.query.elderId);
  if (queryElderId) {
    const matched = elders.value.find((e) => e.id === queryElderId);
    if (matched) return matched;
  }
  const savedId = Number(safeGetItem(lastElderStorageKey.value));
  if (savedId) {
    const matched = elders.value.find((e) => e.id === savedId);
    if (matched) return matched;
  }
  const primaryBind = bindings.value.find((b) => b.bindStatus === 'APPROVED' && b.isPrimary === 1);
  if (primaryBind) {
    const matched = elders.value.find((e) => e.id === primaryBind.elderId);
    if (matched) return matched;
  }
  return elders.value[0];
}

async function initBookingData() {
  loadFailed.value = false;
  loading.value = true;
  try {
    const [elderRes, bindRes] = await Promise.all([
      listBookableEldersApi(),
      isFamilyPort.value
        ? listMyFamilyBindingsApi().catch(() => ({ data: [] as FamilyRelationVO[] }))
        : Promise.resolve({ data: [] as FamilyRelationVO[] }),
    ]);
    elders.value = elderRes.data.records;
    bindings.value = bindRes.data ?? [];

    const initialElder = pickInitialElder();
    const requestedId = Number(route.query.elderId);
    elderUnavailable.value = !!requestedId && requestedId !== initialElder?.id;
    if (initialElder && !elderUnavailable.value) {
      await selectElder(initialElder, Number(route.query.serviceItemId) || 0);
    }
  } catch {
    loadFailed.value = true;
  } finally {
    loading.value = false;
  }
}

watch(
  () => route.query.elderId,
  (val) => {
    const id = Number(val);
    if (!id || !isFamilyPort.value || elders.value.length === 0) return;
    const matched = elders.value.find((e) => e.id === id);
    if (matched) {
      void selectElder(matched);
    }
  },
);

const nextId = submissionId();
const extra = ref<Record<string,string>>({});
const tasks = ref<string[]>([]);
const spec = computed(() => forms[selectedService.value?.category ?? '']);
watch([() => form.elderId, () => form.serviceItemId], () => {
  extra.value = {};
  tasks.value = [];
  if (selectedService.value?.category === 'MEAL') {
    extra.value.period = '午餐';
    tasks.value = [...forms.MEAL.tasks];
    form.appointmentSlot = 'MORNING';
  }
});
function parseLocalDateTime(dateStr: string, hm: string): number {
  const [y, m, d] = dateStr.split('-').map(Number);
  const [h, min] = hm.split(':').map(Number);
  if (!y || !m || !d || Number.isNaN(h) || Number.isNaN(min)) return Number.NaN;
  return new Date(y, m - 1, d, h, min, 0, 0).getTime();
}

function unavailable(slot: ShiftSlot) {
  if (selectedService.value?.category === 'MEAL' && slot !== 'MORNING') return true;
  const end = { MORNING: '12:00', AFTERNOON: '17:30', EVENING: '21:00' }[slot];
  const duration = selectedService.value?.durationMinutes ?? 1;
  const endTime = parseLocalDateTime(form.appointmentDate, end);
  return (
    duration > (slot === 'EVENING' ? 180 : 240) ||
    !Number.isFinite(endTime) ||
    endTime - Date.now() < duration * 60000
  );
}

function ensureAvailableSlot() {
  if (!unavailable(form.appointmentSlot)) return;
  const firstAvailable = SLOT_OPTIONS.find((s) => !unavailable(s.code));
  if (firstAvailable) {
    form.appointmentSlot = firstAvailable.code;
  }
}

watch([() => form.appointmentDate, () => form.serviceItemId], ensureAvailableSlot);

async function handleSubmit() {
  if (submitting.value) return;
  await dismissKeyboard();
  if (!form.elderId) {
    showFailToast('请先选择服务对象');
    return;
  }
  if (!form.serviceItemId) {
    showFailToast('请先选择服务项目');
    return;
  }
  if (!form.appointmentDate || form.appointmentDate < todayStr) {
    showFailToast('预约日期不能早于今天');
    return;
  }
  if (!form.serviceAddress.trim()) {
    showFailToast('请填写上门服务地址');
    return;
  }
  if (!/^1[3-9]\d{9}$/.test(form.contactPhone.trim())) {
    showFailToast('请填写正确的11位联系电话');
    return;
  }

  submitting.value = true;
  try {
    if (unavailable(form.appointmentSlot)) return showFailToast('该时段不可用，请改选日期或时段');
    if (spec.value) {
      const missing = spec.value.fields.find(([key, label]) => !label.includes('选填') && !extra.value[key]?.trim());
      if (missing) return showFailToast('请填写' + missing[1]);
      if (!tasks.value.length) return showFailToast('请至少选择一项服务事项');
    }
    const payload = {
      serviceDetails: spec.value ? { ...extra.value, tasks: tasks.value.join('、') } : undefined,
      elderId: form.elderId,
      serviceItemId: form.serviceItemId,
      appointmentDate: form.appointmentDate,
      appointmentSlot: form.appointmentSlot,
      serviceAddress: form.serviceAddress.trim(),
      contactPhone: form.contactPhone.trim(),
      remark: form.remark.trim() || undefined,
    };
    const requestId = nextId(payload);
    const res = await createOrderApi({ ...payload, requestId }, { silentError: true }).catch(async (err) => {
      const msg = err instanceof Error ? err.message : String(err);
      if (!msg.includes('该时段已有其他服务')) {
        showFailToast(msg || '预约提交失败，请稍后重试');
        throw err;
      }
      await openConfirmDialog({
        title: '预约时段重叠',
        message: '这位老人同一时段还有其他服务，确定继续预约吗？',
        confirmButtonText: '继续预约',
        cancelButtonText: '返回修改',
      });
      return createOrderApi({ ...payload, requestId, confirmSlotConflict: true });
    });
    showSuccessToast('预约提交成功');
    router.replace(`/orders/${res.data}`);
  } catch {
    // 取消确认或已提示错误
  } finally {
    submitting.value = false;
  }
}

onMounted(initBookingData);
</script>

<template>
  <div class="booking-page">
    <van-skeleton title :row="6" :loading="loading">
      <van-empty v-if="loadFailed" description="老人档案加载失败，请检查网络">
        <van-button round type="primary" @click="initBookingData">重新加载</van-button>
      </van-empty>
      <van-empty v-else-if="elderUnavailable" description="无法为原订单中的老人预约，请检查档案或绑定状态">
        <van-button round type="primary" to="/orders">返回订单列表</van-button>
      </van-empty>
      <div v-else-if="elders.length === 0" class="elder-card empty-box">
        <template v-if="isFamilyPort">
          <p class="empty-title">还没有绑定家人</p>
          <p class="empty-desc">
            绑定家人档案并经社区审核通过后，即可在这里为家人预约社区养老服务。
          </p>
          <van-button type="primary" size="large" block round class="empty-cta" @click="router.push('/family')">
            去绑定
          </van-button>
        </template>
        <template v-else>
          <p class="empty-title">请先完善老人档案</p>
          <p class="empty-desc">
            当前账号暂未关联本人老人档案，请联系社区服务驿站协助完善后再进行预约。
          </p>
        </template>
      </div>

      <template v-else>
        <!-- 家属端：固定顶部显示正在为谁预约与切换入口；老年端完全隐藏选人UI -->
        <section v-if="isFamilyPort && selectedElder" class="elder-card family-elder-bar">
          <div class="family-elder-info">
            <span v-if="selectedElderRelation" class="family-bar-label">
              正在以「{{ selectedElderRelation }}」身份为
            </span>
            <span v-else class="family-bar-label">正在为</span>
            <strong class="family-bar-name">{{ selectedElder.name }}</strong>
            <span class="family-bar-label">预约</span>
          </div>
          <button type="button" class="link-btn switch-elder-btn touch-target" @click="elderPickerOpen = true">
            切换
          </button>
        </section>

        <!-- 1. 服务项目 -->
        <section class="elder-card step-card">
          <div class="step-head between">
            <div class="head-left">
              <span class="step-num">1</span>
              <h2 class="step-title">确认服务项目</h2>
            </div>
            <button type="button" class="link-btn touch-target" @click="servicePickerOpen = true">
              更换项目
            </button>
          </div>

          <div v-if="selectedService" class="chosen-service">
            <div class="chosen-top">
              <span class="chosen-name">{{ selectedService.itemName }}</span>
              <span class="chosen-price">¥{{ Number(selectedService.price).toFixed(2) }}</span>
            </div>
            <div class="chosen-meta">
              <span>{{ ServiceCategoryLabelMap[selectedService.category] ?? selectedService.category }}</span>
              <span>· 约 {{ selectedService.durationMinutes }} 分钟</span>
              <span v-if="selectedService.subsidyEligible === 1">· 支持助老补贴</span>
            </div>
          </div>
          <p v-else-if="servicesLoading">正在加载服务…</p>
          <van-button v-else-if="servicesFailed" @click="loadServicesForElder(form.elderId, Number(route.query.serviceItemId) || 0)">
            服务加载失败，点击重试
          </van-button>
          <div v-else class="empty-desc">{{ availableServices.length ? '原项目暂不可用，请点击「更换项目」重新选择' : '暂无可用服务项目' }}</div>
        </section>

        <section v-if="spec" class="elder-card specialist">
          <h2 class="step-title">服务需求</h2>
          <div v-for="[key, label, options] in spec.fields" :key="key" class="spec-field">
            <span class="spec-label">{{ label }}</span>
            <div v-if="options" class="spec-option-grid" role="radiogroup" :aria-label="label">
              <button
                v-for="opt in options"
                :key="opt"
                type="button"
                role="radio"
                :aria-checked="extra[key] === opt"
                class="spec-option-btn touch-target"
                :class="{ 'is-active': extra[key] === opt }"
                @click="extra[key] = opt"
              >
                {{ opt }}
              </button>
            </div>
            <div v-else-if="key === 'time'" class="spec-time-row">
              <button
                type="button"
                class="spec-time-trigger touch-target"
                :class="{ 'has-value': Boolean(extra[key]) }"
                @click="openTimePicker(key)"
              >
                <span>{{ extra[key] || '点击选择预计就诊时间（如 09:00）' }}</span>
                <van-icon name="clock-o" size="20" aria-hidden="true" />
              </button>
              <button
                v-if="extra[key]"
                type="button"
                class="spec-time-clear touch-target"
                aria-label="清除时间"
                @click="clearTimeField(key)"
              >
                清除
              </button>
            </div>
            <input
              v-else
              v-model.trim="extra[key]"
              type="text"
              maxlength="200"
              :inputmode="key === 'contact' ? 'tel' : 'text'"
              :placeholder="`请输入${label}`"
              class="elder-input"
            />
          </div>
          <template v-if="selectedService?.category !== 'MEAL'">
            <strong class="spec-label">服务事项（可多选）</strong>
            <div class="spec-task-grid">
              <label
                v-for="task in spec.tasks"
                :key="task"
                class="spec-task-item touch-target"
                :class="{ 'is-checked': tasks.includes(task) }"
              >
                <input v-model="tasks" type="checkbox" :value="task" />
                <span>{{ task }}</span>
              </label>
            </div>
          </template>
          <p v-else class="spec-meal-tip">午餐配送 11:00–12:00，每次预约一份。</p>
        </section>
        <!-- 2. 预约日期与时段 -->
        <section class="elder-card step-card">
          <div class="step-head">
            <span class="step-num">2</span>
            <h2 class="step-title">选择预约时间</h2>
          </div>

          <div class="quick-dates">
            <button
              type="button"
              class="date-chip touch-target"
              :class="{ 'is-active': form.appointmentDate === todayStr }"
              @click="form.appointmentDate = todayStr"
            >
              <span class="chip-day">今天</span>
              <span class="chip-date">{{ formatChipDate(todayStr) }}</span>
            </button>
            <button
              type="button"
              class="date-chip touch-target"
              :class="{ 'is-active': form.appointmentDate === tomorrowStr }"
              @click="form.appointmentDate = tomorrowStr"
            >
              <span class="chip-day">明天</span>
              <span class="chip-date">{{ formatChipDate(tomorrowStr) }}</span>
            </button>
            <button
              type="button"
              class="date-chip touch-target"
              :class="{ 'is-active': form.appointmentDate === dayAfterStr }"
              @click="form.appointmentDate = dayAfterStr"
            >
              <span class="chip-day">后天</span>
              <span class="chip-date">{{ formatChipDate(dayAfterStr) }}</span>
            </button>
            <button
              type="button"
              class="date-chip touch-target"
              :class="{ 'is-active': isCustomDate }"
              @click="calendarOpen = true"
            >
              <span class="chip-day">其他日期</span>
              <span class="chip-date">
                {{ isCustomDate ? formatChipDate(form.appointmentDate) : '点击选择' }}
              </span>
            </button>
          </div>

          <div class="slot-grid">
            <button
              v-for="slot in SLOT_OPTIONS"
              :key="slot.code"
              type="button"
              class="slot-btn touch-target" :disabled="unavailable(slot.code)"
              :class="{ 'is-active': form.appointmentSlot === slot.code }"
              @click="form.appointmentSlot = slot.code"
            >
              <span class="slot-name">{{ slot.label }}</span>
              <span class="slot-time">{{ slot.timeText }}</span>
            </button>
          </div>
          <p class="slot-schedule-tip">
            所选时段若暂未开放排班，可先提交预约，由社区安排人员。
          </p>
        </section>

        <!-- 3. 地址电话与备注 -->
        <section class="elder-card step-card">
          <div class="step-head">
            <span class="step-num">3</span>
            <h2 class="step-title">上门地址与联系方式</h2>
          </div>

          <label class="field-label" for="appt-addr-input">上门服务地址</label>
          <input
            id="appt-addr-input"
            v-model="form.serviceAddress"
            type="text"
            maxlength="255"
            placeholder="请输入详细楼栋门牌号"
            class="elder-input"
          />

          <label class="field-label" for="appt-phone-input">联系电话</label>
          <input
            id="appt-phone-input"
            v-model="form.contactPhone"
            type="tel"
            maxlength="11"
            placeholder="请输入11位手机号"
            class="elder-input"
          />

          <label class="field-label" for="appt-remark-input">特殊需求备注（选填）</label>
          <textarea
            id="appt-remark-input"
            v-model="form.remark"
            rows="2"
            maxlength="500"
            placeholder="如：请敲门轻一点、需少盐清淡餐食"
            class="elder-textarea"
          />
        </section>

        <Teleport defer to="#mobile-actions">
          <div class="sticky-booking-bar">
            <div class="bar-price-col">
              <span class="bar-price-label">参考金额</span>
              <span class="bar-price-value">
                {{ selectedService ? `¥${Number(selectedService.price).toFixed(2)}` : '¥0.00' }}
              </span>
            </div>
            <van-button
              type="primary"
              size="large"
              round
              class="bar-submit-btn"
              :disabled="!selectedService"
              :loading="submitting"
              @click="handleSubmit"
            >
              {{ isFamilyPort ? '为家人预约' : '立即预约' }}
            </van-button>
          </div>
        </Teleport>
      </template>
    </van-skeleton>

    <van-calendar
      v-model:show="calendarOpen"
      teleport="body"
      close-on-popstate
      :min-date="minCalendarDate"
      :default-date="defaultCalendarDate"
      :color="isFamilyPort ? '#1d4ed8' : '#0f766e'"
      confirm-text="确定日期"
      @confirm="onCalendarConfirm"
    />

    <van-popup v-model:show="timePickerOpen" position="bottom" round teleport="body" close-on-popstate>
      <van-time-picker
        v-model="timePickerValue"
        title="选择预计就诊时间"
        :columns-type="['hour', 'minute']"
        @confirm="onTimePickerConfirm"
        @cancel="timePickerOpen = false"
      />
    </van-popup>

    <van-popup v-model:show="elderPickerOpen" position="bottom" round closeable teleport="body" close-on-popstate>
      <div class="picker-sheet">
        <h3 class="sheet-title">选择要预约的家人</h3>
        <div class="picker-list">
          <button
            v-for="elder in elders"
            :key="elder.id"
            type="button"
            class="select-box touch-target"
            :class="{ 'is-active': form.elderId === elder.id }"
            @click="chooseElder(elder)"
          >
            <div class="select-main">
              <span class="select-name">
                {{ elder.name }}
                <template v-if="elderRelationMap.get(elder.id)">
                  （我是TA的{{ elderRelationMap.get(elder.id) }}）
                </template>
              </span>
              <span class="select-tag">{{ elder.communityName }}</span>
            </div>
            <p class="select-sub">{{ elder.address }}</p>
          </button>
        </div>
      </div>
    </van-popup>

    <van-popup v-model:show="servicePickerOpen" position="bottom" round closeable teleport="body" close-on-popstate>
      <div class="picker-sheet">
        <h3 class="sheet-title">选择社区养老服务项目</h3>
        <div class="picker-list">
          <button
            v-for="item in availableServices"
            :key="item.id"
            type="button"
            class="select-box touch-target"
            :class="{ 'is-active': form.serviceItemId === item.id }"
            @click="chooseService(item)"
          >
            <div class="select-main">
              <span class="select-name">{{ item.itemName }}</span>
              <span class="chosen-price">¥{{ Number(item.price).toFixed(0) }}/次</span>
            </div>
            <p class="select-sub">
              {{ ServiceCategoryLabelMap[item.category] ?? item.category }} · 约 {{ item.durationMinutes }} 分钟
            </p>
          </button>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<style scoped>
.specialist {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.spec-field {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.spec-label {
  font-size: var(--elder-scale-body);
  font-weight: 600;
  color: var(--elder-text-secondary);
}

.spec-option-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
}

.spec-option-btn {
  flex: 1 1 auto;
  min-inline-size: 5.5rem;
  padding: 0.5rem 0.9rem;
  border-radius: 10px;
  border: 1.5px solid var(--elder-border);
  background: #ffffff;
  color: var(--elder-text-primary);
  font-size: var(--elder-scale-body);
  font-weight: 600;
  cursor: pointer;
}

.spec-option-btn.is-active {
  border-color: var(--elder-brand);
  background: var(--elder-brand-soft);
  color: var(--elder-brand-text);
}

.spec-time-row {
  display: flex;
  align-items: stretch;
  gap: 0.5rem;
}

.spec-time-trigger {
  flex: 1;
  min-width: 0;
  padding: 0.65rem 0.85rem;
  border-radius: 10px;
  border: 1.5px solid var(--elder-border);
  background: #ffffff;
  color: var(--elder-text-muted);
  font-size: var(--elder-scale-body);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  text-align: left;
  cursor: pointer;
}

.spec-time-trigger.has-value {
  color: var(--elder-text-primary);
  font-weight: 600;
  border-color: var(--elder-brand);
}

.spec-time-clear {
  flex-shrink: 0;
  padding: 0 0.75rem;
  border-radius: 10px;
  border: 1.5px solid var(--elder-border);
  background: #f8fafc;
  color: var(--elder-text-secondary);
  font-size: var(--elder-scale-small);
  font-weight: 600;
  cursor: pointer;
}

.spec-task-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.55rem;
}

.spec-task-item {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.6rem 0.75rem;
  border-radius: 10px;
  border: 1.5px solid var(--elder-border);
  background: #ffffff;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-primary);
  cursor: pointer;
}

.spec-task-item.is-checked {
  border-color: var(--elder-brand);
  background: var(--elder-brand-soft);
  color: var(--elder-brand-text);
  font-weight: 600;
}

.spec-task-item input[type='checkbox'] {
  width: 22px;
  height: 22px;
  flex-shrink: 0;
  margin: 0;
}

.spec-meal-tip {
  margin: 0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.slot-btn:disabled {
  opacity: 0.48;
  text-decoration: line-through;
}
.booking-page {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.family-elder-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  border-left: 4px solid var(--elder-brand);
  background: linear-gradient(180deg, #ffffff 0%, #f7fcfa 100%);
}

.family-elder-info {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 0.25rem;
  min-width: 0;
  font-size: var(--elder-scale-body);
}

.family-bar-label {
  color: var(--elder-text-secondary);
}

.family-bar-name {
  font-weight: 800;
  color: var(--elder-text-primary);
}

.family-bar-rel {
  font-size: var(--elder-scale-small);
  color: var(--elder-brand-text);
  font-weight: 600;
}

.switch-elder-btn {
  flex-shrink: 0;
  padding: 0 0.45rem;
}

.empty-cta {
  margin-top: 1rem;
}

.step-card {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.step-head {
  display: flex;
  align-items: center;
  gap: 0.55rem;
}

.step-head.between {
  justify-content: space-between;
}

.head-left {
  display: flex;
  align-items: center;
  gap: 0.55rem;
}

.step-num {
  width: 28px;
  height: 28px;
  border-radius: 999px;
  background: var(--elder-brand);
  color: #ffffff;
  font-size: var(--elder-scale-small);
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.step-title {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.link-btn {
  border: none;
  background: transparent;
  color: var(--elder-brand-text);
  font-size: var(--elder-scale-body);
  font-weight: 700;
  cursor: pointer;
}

.elder-list,
.picker-list {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
}

.select-box {
  width: 100%;
  text-align: left;
  padding: 0.85rem 0.95rem;
  border-radius: 12px;
  border: 1.5px solid var(--elder-border);
  background: #ffffff;
  cursor: pointer;
}

.select-box.is-active {
  border-color: var(--elder-brand);
  background: var(--elder-brand-soft);
}

.select-main {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.select-name {
  font-size: var(--elder-scale-body);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.select-tag {
  font-size: var(--elder-scale-small);
  color: var(--elder-brand-text);
  font-weight: 600;
}

.select-sub {
  margin: 0.3rem 0 0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.chosen-service {
  padding: 0.85rem;
  border-radius: 12px;
  background: var(--elder-brand-soft);
  border: 1px solid #a7f3d0;
}

.chosen-top {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.25rem 0.5rem;
}

.chosen-name {
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.chosen-price {
  font-size: var(--elder-scale-title);
  font-weight: 800;
  color: var(--elder-brand-text);
}

.chosen-meta {
  margin-top: 0.35rem;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.quick-dates {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.55rem;
}

.date-chip {
  padding: 0.55rem 0.45rem;
  border-radius: 10px;
  border: 1.5px solid var(--elder-border);
  background: #ffffff;
  color: var(--elder-text-primary);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.15rem;
  cursor: pointer;
}

.date-chip.is-active {
  border-color: var(--elder-brand);
  background: var(--elder-brand);
  color: #ffffff;
}

.chip-day {
  font-size: var(--elder-scale-body);
  font-weight: 700;
  line-height: 1.25;
}

.chip-date {
  font-size: var(--elder-scale-small);
  opacity: 0.88;
  line-height: 1.25;
}

/* 时段：放大字号后三列放不下「08:00 - 12:00」，改为每行一个、名称左时间右 */
.slot-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 0.55rem;
  margin-top: 0.25rem;
}

.slot-btn {
  padding: 0.7rem 1rem;
  border-radius: 12px;
  border: 1.5px solid var(--elder-border);
  background: #ffffff;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.2rem 0.75rem;
  cursor: pointer;
}

.slot-btn.is-active {
  border-color: var(--elder-brand);
  background: var(--elder-brand-soft);
}

.slot-name {
  font-size: var(--elder-scale-body);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.slot-time {
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.slot-schedule-tip {
  margin: 0.65rem 0 0;
  font-size: var(--elder-scale-small);
  line-height: 1.5;
  color: var(--elder-text-muted);
}

.field-label {
  font-size: var(--elder-scale-body);
  font-weight: 600;
  color: var(--elder-text-secondary);
}

.elder-input,
.elder-textarea {
  width: 100%;
  min-block-size: var(--elder-touch-min);
  padding: 0.65rem 0.85rem;
  border-radius: 10px;
  border: 1.5px solid var(--elder-border);
  font-size: var(--elder-scale-body);
  color: var(--elder-text-primary);
  background: #ffffff;
}

.elder-textarea {
  min-block-size: 76px;
  resize: vertical;
}

.sticky-booking-bar {
  padding: 0.75rem 1rem;
  background: rgba(255, 255, 255, 0.96);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
  border-top: 1px solid #e2e8f0;
  box-shadow: 0 -4px 16px rgba(15, 23, 42, 0.08);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.9rem;
}

.bar-price-col {
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
}

.bar-price-label {
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.bar-price-value {
  font-size: var(--elder-scale-title);
  font-weight: 800;
  color: var(--elder-brand-text);
}

.bar-submit-btn {
  flex: 1;
  min-width: 0;
  max-width: 240px;
  padding-inline: 1rem;
  font-size: var(--elder-scale-body);
  font-weight: 700;
  white-space: nowrap;
}

.empty-box {
  text-align: center;
  padding: 2rem 1rem;
}

.empty-title {
  margin: 0 0 0.5rem;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.empty-desc {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
}

.picker-sheet {
  padding: 1.25rem 1rem 1.5rem;
  max-block-size: 75vh;
  max-block-size: 75dvh;
  max-block-size: calc(var(--app-height, 100dvh) * 0.75);
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
}

.sheet-title {
  margin: 0 0 0.9rem;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}
</style>
