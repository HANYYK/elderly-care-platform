<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { showFailToast, showSuccessToast } from 'vant';
import {
  ServiceCategoryLabelMap,
  type ElderProfileVO,
  type ServiceItemVO,
  type ShiftSlot,
} from '@shared/index';
import { createOrderApi, listBookableEldersApi } from '@/api/order';
import { listServiceItemsApi } from '@/api/service';
import { useMobileAuthStore } from '@/stores/auth';

const route = useRoute();
const router = useRouter();
const authStore = useMobileAuthStore();

function formatDate(offsetDays = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

const todayStr = formatDate(0);
const tomorrowStr = formatDate(1);
const dayAfterStr = formatDate(2);

const SLOT_OPTIONS: { code: ShiftSlot; label: string; timeText: string }[] = [
  { code: 'MORNING', label: '上午', timeText: '08:00 - 12:00' },
  { code: 'AFTERNOON', label: '下午', timeText: '13:30 - 17:30' },
  { code: 'EVENING', label: '晚间', timeText: '18:00 - 21:00' },
];

const loading = ref(false);
const submitting = ref(false);
const elders = ref<ElderProfileVO[]>([]);
const services = ref<ServiceItemVO[]>([]);
const servicePickerOpen = ref(false);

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

const availableServices = computed(() => {
  if (!selectedElder.value) return services.value;
  const commId = selectedElder.value.communityId;
  return services.value.filter((s) => s.communityId === null || s.communityId === commId);
});

const selectedService = computed(
  () => availableServices.value.find((s) => s.id === form.serviceItemId) ?? null,
);

function selectElder(elder: ElderProfileVO) {
  form.elderId = elder.id;
  form.serviceAddress = elder.address || form.serviceAddress;
  form.contactPhone = authStore.user?.phone || elder.phone || form.contactPhone;
  // 切换老人后若原选项目不适用该老人社区，则重置为首项
  if (!availableServices.value.some((s) => s.id === form.serviceItemId)) {
    form.serviceItemId = availableServices.value[0]?.id ?? 0;
  }
}

function chooseService(item: ServiceItemVO) {
  form.serviceItemId = item.id;
  servicePickerOpen.value = false;
}

async function initBookingData() {
  loading.value = true;
  try {
    const [elderRes, itemRes] = await Promise.all([
      listBookableEldersApi(),
      listServiceItemsApi(),
    ]);
    elders.value = elderRes.data.records;
    services.value = itemRes.data;

    if (elders.value.length > 0) {
      selectElder(elders.value[0]);
    }
    const queryItemId = Number(route.query.serviceItemId);
    if (queryItemId && availableServices.value.some((s) => s.id === queryItemId)) {
      form.serviceItemId = queryItemId;
    } else if (availableServices.value.length > 0) {
      form.serviceItemId = availableServices.value[0].id;
    }
  } finally {
    loading.value = false;
  }
}

async function handleSubmit() {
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
    const res = await createOrderApi({
      elderId: form.elderId,
      serviceItemId: form.serviceItemId,
      appointmentDate: form.appointmentDate,
      appointmentSlot: form.appointmentSlot,
      serviceAddress: form.serviceAddress.trim(),
      contactPhone: form.contactPhone.trim(),
      remark: form.remark.trim() || undefined,
    });
    showSuccessToast('预约提交成功');
    router.replace(`/orders/${res.data}`);
  } finally {
    submitting.value = false;
  }
}

onMounted(initBookingData);
</script>

<template>
  <div class="booking-page">
    <van-skeleton title :row="6" :loading="loading">
      <div v-if="elders.length === 0" class="elder-card empty-box">
        <p class="empty-title">暂无可用的老人档案</p>
        <p class="empty-desc">
          家属账号需先绑定老人档案并经社区审核通过后方可代约，请联系社区服务驿站协助处理。
        </p>
      </div>

      <template v-else>
        <!-- 1. 服务对象 -->
        <section class="elder-card step-card">
          <div class="step-head">
            <span class="step-num">1</span>
            <h2 class="step-title">选择服务对象</h2>
          </div>
          <div class="elder-list">
            <button
              v-for="elder in elders"
              :key="elder.id"
              type="button"
              class="select-box touch-target"
              :class="{ 'is-active': form.elderId === elder.id }"
              @click="selectElder(elder)"
            >
              <div class="select-main">
                <span class="select-name">{{ elder.name }}</span>
                <span class="select-tag">{{ elder.communityName }}</span>
              </div>
              <p class="select-sub">{{ elder.address }}</p>
            </button>
          </div>
        </section>

        <!-- 2. 服务项目 -->
        <section class="elder-card step-card">
          <div class="step-head between">
            <div class="head-left">
              <span class="step-num">2</span>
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
          <div v-else class="empty-desc">暂无可用服务项目</div>
        </section>

        <!-- 3. 预约日期与时段 -->
        <section class="elder-card step-card">
          <div class="step-head">
            <span class="step-num">3</span>
            <h2 class="step-title">选择预约时间</h2>
          </div>

          <div class="quick-dates">
            <button
              type="button"
              class="date-chip touch-target"
              :class="{ 'is-active': form.appointmentDate === todayStr }"
              @click="form.appointmentDate = todayStr"
            >
              今天 ({{ todayStr.slice(5) }})
            </button>
            <button
              type="button"
              class="date-chip touch-target"
              :class="{ 'is-active': form.appointmentDate === tomorrowStr }"
              @click="form.appointmentDate = tomorrowStr"
            >
              明天 ({{ tomorrowStr.slice(5) }})
            </button>
            <button
              type="button"
              class="date-chip touch-target"
              :class="{ 'is-active': form.appointmentDate === dayAfterStr }"
              @click="form.appointmentDate = dayAfterStr"
            >
              后天 ({{ dayAfterStr.slice(5) }})
            </button>
          </div>

          <label class="field-label" for="appt-date-input">自定义日期</label>
          <input
            id="appt-date-input"
            v-model="form.appointmentDate"
            type="date"
            :min="todayStr"
            class="elder-input"
          />

          <div class="slot-grid">
            <button
              v-for="slot in SLOT_OPTIONS"
              :key="slot.code"
              type="button"
              class="slot-btn touch-target"
              :class="{ 'is-active': form.appointmentSlot === slot.code }"
              @click="form.appointmentSlot = slot.code"
            >
              <span class="slot-name">{{ slot.label }}</span>
              <span class="slot-time">{{ slot.timeText }}</span>
            </button>
          </div>
        </section>

        <!-- 4. 地址电话与备注 -->
        <section class="elder-card step-card">
          <div class="step-head">
            <span class="step-num">4</span>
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

        <div class="submit-bar">
          <van-button
            type="primary"
            size="large"
            block
            round
            :loading="submitting"
            @click="handleSubmit"
          >
            {{
              selectedService
                ? `确认提交预约（¥${Number(selectedService.price).toFixed(2)}）`
                : '确认提交预约'
            }}
          </van-button>
        </div>
      </template>
    </van-skeleton>

    <van-popup v-model:show="servicePickerOpen" position="bottom" round closeable>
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
.booking-page {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
  padding-bottom: 1rem;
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
  font-size: 0.95rem;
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
  color: var(--elder-brand);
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
  font-size: 0.875rem;
  color: var(--elder-brand);
  font-weight: 600;
}

.select-sub {
  margin: 0.3rem 0 0;
  font-size: 0.92rem;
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
  align-items: baseline;
  justify-content: space-between;
  gap: 0.5rem;
}

.chosen-name {
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.chosen-price {
  font-size: var(--elder-scale-title);
  font-weight: 800;
  color: var(--elder-brand);
}

.chosen-meta {
  margin-top: 0.35rem;
  font-size: 0.95rem;
  color: var(--elder-text-secondary);
}

.quick-dates {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 0.5rem;
}

.date-chip {
  padding: 0.55rem 0.35rem;
  border-radius: 10px;
  border: 1.5px solid var(--elder-border);
  background: #ffffff;
  color: var(--elder-text-primary);
  font-size: 0.95rem;
  font-weight: 600;
  cursor: pointer;
}

.date-chip.is-active {
  border-color: var(--elder-brand);
  background: var(--elder-brand);
  color: #ffffff;
}

.slot-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 0.55rem;
  margin-top: 0.25rem;
}

.slot-btn {
  padding: 0.7rem 0.4rem;
  border-radius: 12px;
  border: 1.5px solid var(--elder-border);
  background: #ffffff;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.2rem;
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
  font-size: 0.8rem;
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
  min-block-size: 48px;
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

.submit-bar {
  margin-top: 0.35rem;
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
  max-block-size: 75dvh;
  overflow-y: auto;
}

.sheet-title {
  margin: 0 0 0.9rem;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}
</style>
