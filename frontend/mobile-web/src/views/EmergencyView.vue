<script setup lang="ts">
import { submissionId } from '@/serviceForms';
import { myEmergencies } from '@/api/emergency';
import { computed, onMounted, reactive, ref, onUnmounted, watch } from 'vue';
import { useRouter } from 'vue-router';
import { showFailToast } from 'vant';
import {
  EmergencySeverityLabelMap,
  EmergencyTypeLabelMap,
  sanitizeTel,
  type CommunityInfo,
  type ElderProfileVO,
  type EmergencyEventVO,
} from '@shared/index';
import { reportEmergencyApi } from '@/api/emergency';
import { listBookableEldersApi } from '@/api/order';
import { listCommunitiesApi } from '@/api/service';
import { useMobileAuthStore } from '@/stores/auth';
import { openConfirmDialog } from '@/utils/dialog';

const router = useRouter();
const authStore = useMobileAuthStore();

const EVENT_TYPE_OPTIONS = [
  { code: 'FALL', label: '跌倒求助', desc: '滑倒、摔伤或行动受阻', icon: 'warning-o' },
  { code: 'DISCOMFORT', label: '身体不适', desc: '头晕、胸闷或突发不适', icon: 'like-o' },
  { code: 'DEVICE_ALERT', label: '设备告警', desc: '呼叫器、燃气或水电异常', icon: 'shield-o' },
  { code: 'OTHER', label: '其他紧急', desc: '其他需社区立即上门帮助', icon: 'phone-o' },
] as const;

const SEVERITY_OPTIONS = [
  { code: 'HIGH', label: '高危紧急', hint: '需立即上门' },
  { code: 'MEDIUM', label: '中度紧急', hint: '尽快联系核查' },
  { code: 'LOW', label: '一般求助', hint: '常规应急协助' },
] as const;

const QUICK_DESCRIPTIONS = [
  '老人在家中不慎跌倒，需要社区人员立即上门协助',
  '老人突发头晕不适，请社区值班员尽快上门探访并联系家属',
  '家中安全提醒触发，请社区工作人员核查确认',
];

const loading = ref(true);
const loadFailed = ref(false);
const contactFailed = ref(false);
const submitting = ref(false);
const confirming = ref(false);
const elders = ref<ElderProfileVO[]>([]);
const communities = ref<CommunityInfo[]>([]);
const submittedEvent = ref<EmergencyEventVO | null>(null);

const form = reactive({
  elderId: 0,
  eventType: 'FALL' as string,
  severityLevel: 'HIGH' as string,
  locationText: '',
  description: '',
});

const selectedElder = computed(
  () => elders.value.find((e) => e.id === form.elderId) ?? null,
);

const communityContact = computed(() => {
  const commId = selectedElder.value?.communityId;
  return communities.value.find((c) => c.id === commId) ?? null;
});

const communityTelHref = computed(() => {
  const clean = sanitizeTel(communityContact.value?.contactPhone);
  return clean ? `tel:${clean}` : '';
});

function selectElder(elder: ElderProfileVO) {
  if (confirming.value || submitting.value || form.elderId === elder.id) return;
  form.elderId = elder.id;
  form.locationText = elder.address || '';
  form.description = '';
  form.eventType = 'FALL';
  form.severityLevel = 'HIGH';
}

async function applyQuickDescription(text: string) {
  const original = form.description;
  if (!original.trim()) {
    form.description = text;
    return;
  }
  if (original.length + 1 + text.length > 500) {
    showFailToast('追加后超过500字，已保留原文');
    return;
  }
  try {
    await openConfirmDialog({ title: '将这句话追加到描述末尾？', message: text, confirmButtonText: '追加' });
    form.description = original + '\n' + text;
  } catch {
    // 取消时保留原文
  }
}

async function loadContacts() {
  contactFailed.value = false;
  try {
    communities.value = (await listCommunitiesApi()).data;
  } catch {
    communities.value = [];
    contactFailed.value = true;
  }
}

async function initData() {
  loading.value = true;
  loadFailed.value = false;
  try {
    const elderRes = await listBookableEldersApi();
    elders.value = elderRes.data.records;
    if (elders.value.length) selectElder(elders.value[0]);
  } catch {
    loadFailed.value = true;
  } finally {
    loading.value = false;
  }
}

async function handleSubmitReport(quick = false) {
  if (confirming.value || submitting.value) return;
  if (!form.elderId || !selectedElder.value) {
    showFailToast('请先选择需要求助的老人');
    return;
  }
  const location = form.locationText.trim();
  if (!location) {
    showFailToast('请填写发生地点');
    return;
  }
  const eventType = quick ? 'OTHER' : form.eventType;
  const severityLevel = quick ? 'HIGH' : form.severityLevel;
  const desc = form.description.trim() || (quick ? '紧急求助，请尽快联系并核实现场情况。' : '');
  if (!desc) {
    showFailToast('请简述紧急情况，或点击下方快捷语句填入');
    return;
  }

  const typeLabel = quick ? '快速求助' : EmergencyTypeLabelMap[eventType] ?? eventType;
  const severityLabel = EmergencySeverityLabelMap[severityLevel] ?? severityLevel;

  const notifyTarget = communityContact.value?.communityName || '所属社区';
  const submitActionText = authStore.isFamilyPort ? '为家人发送求助' : '发送求助';

  confirming.value = true;
  try {
    await openConfirmDialog({
      title: '确认发送求助？',
      message:
        `求助人：${selectedElder.value.name}\n` +
        `事件类型：${typeLabel}\n` +
        `严重程度：${severityLabel}\n` +
        `发生地点：${location}\n` +
        `通知对象：${notifyTarget}值班工作人员`,
      confirmButtonText: submitActionText,
      confirmButtonColor: '#b91c1c',
      cancelButtonText: '返回检查',
    });
  } catch {
    return;
  } finally {
    confirming.value = false;
  }

  submitting.value = true;
  try {
    const body = {
      elderId: form.elderId,
      eventType,
      severityLevel,
      locationText: location,
      description: desc,
    };
    const res = await reportEmergencyApi({...body,requestId: nextId(body)});
    submittedEvent.value = res.data;
  } catch {
    // 统一由拦截器提示
  } finally {
    submitting.value = false;
  }
}

function resetForAnotherReport() {
  submittedEvent.value = null;
  nextId = submissionId();
  form.description = '';
}

let nextId = submissionId();
const history = ref<EmergencyEventVO[]>([]);
const labels:Record<string,string> = {REPORTED:'等待受理', PROCESSING:'已受理，处置中',RESOLVED:'已解决',FALSE_ALARM:'已按误报结案'};
const receipt = computed(()=>{
  const row=submittedEvent.value;
  if(!row) return '';
  if(row.eventStatus!=='REPORTED') return labels[row.eventStatus] || '求助已登记';
  if(row.communityNotified==null) return '求助已登记，等待受理';
  if(row.communityNotified>0) return '已发送社区站内通知，等待受理';
  return row.areaNotified ? '已转告区域管理员，等待受理' : '已登记，暂无可通知人员，请主动联系社区';
});
let seq=0;
async function reload() {
  if (!form.elderId || document.hidden) return;
  const current=++seq;
  try {
    const {data}=await myEmergencies(form.elderId);
    if(current!==seq) return;
    history.value=data;
    if(submittedEvent.value) submittedEvent.value=data.find(x=>x.id===submittedEvent.value?.id)??submittedEvent.value;
  } catch { if(current===seq) history.value=[]; }
}
watch(()=>form.elderId,()=>{seq++;history.value=[]; void reload()});
const handleVisibilityChange = () => {
  if (!document.hidden) {
    void reload();
  }
};
const timer=window.setInterval(()=>{
  if(!submittedEvent.value || ['REPORTED','PROCESSING'].includes(submittedEvent.value.eventStatus)) void reload()
},15000);
onUnmounted(()=>{
  seq++;
  clearInterval(timer);
  document.removeEventListener('visibilitychange', handleVisibilityChange);
});
onMounted(() => {
  document.addEventListener('visibilitychange', handleVisibilityChange);
  void loadContacts();
  void initData();
});
</script>

<template>
  <div class="emergency-page">
    <div class="life-safety-banner" role="note">
      <van-icon name="phone-circle-o" size="24" class="banner-icon" aria-hidden="true" />
      <div class="banner-body">
        <span>如遇意识不清、呼吸困难等生命危急情况，请立即拨打急救或报警电话：</span>
        <div class="dial-links">
          <a href="tel:120" class="dial-pill touch-target">
            <van-icon name="phone-o" size="18" aria-hidden="true" />
            <span>拨打 120</span>
          </a>
          <a href="tel:110" class="dial-pill touch-target">
            <van-icon name="phone-o" size="18" aria-hidden="true" />
            <span>拨打 110</span>
          </a>
        </div>
      </div>
    </div>

    <van-button v-if="contactFailed" block plain @click="loadContacts">
      社区电话加载失败，点击重试（不影响求助）
    </van-button>

    <!-- 提交成功后：展示“社区已收到”回执 -->
    <section
      v-if="submittedEvent"
      class="elder-card receipt-card"
      role="status"
      aria-live="polite"
    >
      <div class="receipt-icon-wrap" aria-hidden="true">
        <van-icon name="passed" size="46" color="#15803d" />
      </div>
      <h1 class="receipt-title">{{ receipt }}</h1>
      <p class="receipt-subtitle">
        站内通知不代表工作人员已经到达。紧急情况请直接拨打急救或报警电话。
      </p>

      <div class="receipt-info">
        <div class="receipt-row">
          <span>事件编号</span>
          <strong>{{ submittedEvent.eventNo }}</strong>
        </div>
        <div class="receipt-row">
          <span>涉事老人</span>
          <strong>{{ submittedEvent.elderName }}</strong>
        </div>
        <div class="receipt-row">
          <span>事件类型</span>
          <strong>{{ submittedEvent.eventTypeLabel }}</strong>
        </div>
        <div class="receipt-row">
          <span>紧急程度</span>
          <strong class="text-danger">
            {{ EmergencySeverityLabelMap[submittedEvent.severityLevel] ?? submittedEvent.severityLevel }}
          </strong>
        </div>
        <div class="receipt-row">
          <span>发生地点</span>
          <strong>{{ submittedEvent.locationText }}</strong>
        </div>
        <div class="receipt-row">
          <span>当前状态</span>
          <strong class="text-brand">{{labels[submittedEvent.eventStatus]}}</strong>
        </div>
        <div class="receipt-row" v-if="submittedEvent.escalatedAt">区域升级 {{submittedEvent.escalatedAt}}</div>
        <div class="receipt-row" v-if="submittedEvent.handledAt">受理 {{submittedEvent.handledAt}}</div>
        <div class="receipt-row" v-if="submittedEvent.resolvedAt">{{submittedEvent.resolvedAt}} {{submittedEvent.handleResult}}</div>
        <div>
        </div>
      </div>

      <div
        v-if="communityContact && (communityContact.contactName || communityContact.contactPhone)"
        class="contact-box"
      >
        <span>社区值班联系人：<strong>{{ communityContact.contactName || '社区工作人员' }}</strong></span>
        <a v-if="communityTelHref" :href="communityTelHref" class="contact-tel-btn touch-target">
          <van-icon name="phone-o" size="18" aria-hidden="true" />
          <span>拨打 {{ communityContact.contactPhone }}</span>
        </a>
      </div>

      <div class="receipt-actions">
        <van-button type="primary" size="large" block round @click="router.replace('/home')">
          返回首页
        </van-button>
        <van-button plain type="danger" size="large" block round @click="resetForAnotherReport">
          发起新的求助
        </van-button>
      </div>
    </section>

    <!-- 上报表单 -->
    <van-skeleton v-else title :row="6" :loading="loading">
      <van-empty v-if="loadFailed" description="老人档案加载失败，请检查网络">
        <van-button round type="primary" @click="initData">重新加载</van-button>
      </van-empty>
      <div v-else-if="elders.length === 0" class="elder-card empty-elder-box">
        <template v-if="authStore.isFamilyPort">
          <p class="empty-title">暂未找到可上报的家人档案</p>
          <p class="empty-desc">
            家属账号需先完成老人绑定并由社区审核通过后，方可代为发起紧急求助上报。
          </p>
          <van-button type="primary" size="large" block round @click="router.push('/family')">
            去绑定
          </van-button>
        </template>
        <template v-else>
          <p class="empty-title">暂未关联本人老人档案</p>
          <p class="empty-desc">
            当前账号尚未关联老人档案，请联系社区服务驿站完善档案后再发起紧急求助。如遇危及生命的紧急情况，请直接拨打 120。
          </p>
        </template>
      </div>

      <form v-else id="emergency-report" class="report-form" novalidate @submit.prevent="handleSubmitReport()">
        <!-- 1. 涉事老人选择 -->
        <section class="elder-card form-section">
          <h2 class="elder-section-heading section-heading">
            {{ authStore.isFamilyPort ? '选择需要求助的家人' : '选择求助老人' }}
          </h2>
          <div class="elder-chip-list">
            <button
              v-for="elder in elders"
              :key="elder.id"
              type="button"
              class="elder-chip touch-target"
              :class="{ active: form.elderId === elder.id }"
              :aria-pressed="form.elderId === elder.id"
              @click="selectElder(elder)"
            >
              <span class="chip-name">{{ elder.name }}</span>
              <span class="chip-sub">{{ elder.elderCode }}</span>
            </button>
          </div>
        </section>

        <section class="elder-card form-section">
          <label class="field-label" for="emg-location">发生地点（必填）</label>
          <input
            id="emg-location"
            v-model="form.locationText"
            type="text"
            maxlength="255"
            class="large-input"
            placeholder="例如：阳光花园1号楼101室客厅"
          />

          <van-button block round type="danger" size="large" :disabled="submitting" @click="handleSubmitReport(true)">
            快速向社区求助
          </van-button>
          <p>确认地点后按高危紧急发送，无需填写下方详情。</p>
          <a v-if="communityTelHref" :href="communityTelHref" class="contact-tel-btn touch-target">
            拨打社区电话 {{ communityContact?.contactPhone }}
          </a>
        </section>

        <h2 class="elder-section-heading">或填写详情后发送求助</h2>
        <section class="elder-card form-section">
          <h2 class="elder-section-heading section-heading">选择紧急事件类型</h2>
          <div class="type-grid">
            <button
              v-for="item in EVENT_TYPE_OPTIONS"
              :key="item.code"
              type="button"
              class="type-btn touch-target"
              :class="{ active: form.eventType === item.code }"
              :aria-pressed="form.eventType === item.code"
              @click="form.eventType = item.code"
            >
              <van-icon :name="item.icon" size="26" aria-hidden="true" />
              <span class="type-label">{{ item.label }}</span>
              <span class="type-desc">{{ item.desc }}</span>
            </button>
          </div>
        </section>

        <!-- 3. 严重程度 -->
        <section class="elder-card form-section">
          <h2 class="elder-section-heading section-heading">选择紧急程度</h2>
          <div class="severity-row">
            <button
              v-for="item in SEVERITY_OPTIONS"
              :key="item.code"
              type="button"
              class="severity-btn touch-target"
              :class="[`sev-${item.code.toLowerCase()}`, { active: form.severityLevel === item.code }]"
              :aria-pressed="form.severityLevel === item.code"
              @click="form.severityLevel = item.code"
            >
              <span class="sev-label">{{ item.label }}</span>
              <span class="sev-hint">{{ item.hint }}</span>
            </button>
          </div>
        </section>

        <!-- 4. 地点与说明 -->
        <section class="elder-card form-section">
          <h2 class="elder-section-heading section-heading">情况说明</h2>
          <label class="field-label" for="emg-desc">情况简述（必填）</label>
          <textarea
            id="emg-desc"
            v-model="form.description"
            rows="3"
            maxlength="500"
            class="large-textarea"
            placeholder="请简要说明目前状况，或点击下方常用语句快速填入"
          />

          <div class="quick-phrases">
            <span class="phrase-title">快捷填入：</span>
            <button
              v-for="(phrase, idx) in QUICK_DESCRIPTIONS"
              :key="idx"
              type="button"
              class="phrase-btn touch-target"
              @click="applyQuickDescription(phrase)"
            >
              {{ phrase }}
            </button>
          </div>
        </section>

        <Teleport defer to="#mobile-actions">
          <div class="sticky-sos-bar">
            <button
              type="submit" form="emergency-report"
              class="submit-sos-btn touch-target"
              :disabled="submitting"
            >
              <van-icon name="warning-o" size="26" aria-hidden="true" />
              <span>
                {{
                  submitting
                    ? '正在发送…'
                    : authStore.isFamilyPort
                      ? '为家人发送求助'
                      : '发送求助'
                }}
              </span>
            </button>
          </div>
        </Teleport>
      </form>
    </van-skeleton>
    <section v-if="!submittedEvent && history.length" class="elder-card" style="padding:16px">
      <h2>近30次求助</h2>
      <van-cell v-for="item in history" :key="item.id" is-link :title="item.eventTypeLabel" :label="item.createTime" :value="labels[item.eventStatus]" @click="!submitting && !confirming && (submittedEvent=item)" />
    </section>
  </div>
</template>

<style scoped>
.emergency-page {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.life-safety-banner {
  display: flex;
  align-items: flex-start;
  gap: 0.65rem;
  padding: 0.9rem 1rem;
  border-radius: 14px;
  background-color: #fef2f2;
  border: 1.5px solid #fca5a5;
  color: #991b1b;
  font-size: var(--elder-scale-small);
  line-height: 1.5;
}

.banner-icon {
  flex-shrink: 0;
  margin-top: 0.1rem;
}

.banner-body {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.dial-links {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
}

.dial-pill {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.35rem 0.9rem;
  border-radius: 999px;
  background-color: var(--elder-urgent-strong);
  color: #ffffff;
  font-size: var(--elder-scale-small);
  font-weight: 700;
  text-decoration: none;
}

.report-form {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.form-section {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.section-heading {
  margin: 0;
}

.elder-chip-list {
  display: flex;
  flex-wrap: wrap;
  gap: 0.65rem;
}

.elder-chip {
  flex: 1 1 44%;
  min-height: var(--elder-touch-min);
  padding: 0.65rem 0.9rem;
  border-radius: 12px;
  border: 2px solid #cbd5e1;
  background: #ffffff;
  color: #1e293b;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.15rem;
  cursor: pointer;
}

.elder-chip.active {
  border-color: #0f766e;
  background-color: #f0fdfa;
  color: var(--elder-brand-text);
}

.chip-name {
  font-size: var(--elder-scale-body);
  font-weight: 700;
}

.chip-sub {
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.type-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.7rem;
}

.type-btn {
  min-height: 84px;
  padding: 0.8rem 0.75rem;
  border-radius: 14px;
  border: 2px solid #cbd5e1;
  background: #ffffff;
  color: #1e293b;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  text-align: left;
  gap: 0.25rem;
  cursor: pointer;
}

.type-btn.active {
  border-color: #dc2626;
  background-color: #fef2f2;
  color: #b91c1c;
}

.type-label {
  font-size: var(--elder-scale-body);
  font-weight: 700;
}

.type-desc {
  font-size: var(--elder-scale-small);
  color: #475569;
}

/* 紧急程度：放大后三列放不下提示语，改为每行一项、等级左提示右 */
.severity-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 0.6rem;
}

.severity-btn {
  min-height: var(--elder-touch-min);
  padding: 0.65rem 1rem;
  border-radius: 12px;
  border: 2px solid #cbd5e1;
  background: #ffffff;
  color: #1e293b;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.2rem 0.75rem;
  text-align: left;
  cursor: pointer;
}

.severity-btn.sev-high.active {
  border-color: #dc2626;
  background-color: var(--elder-urgent-strong);
  color: #ffffff;
}

.severity-btn.sev-medium.active {
  border-color: #d97706;
  background-color: #fffbeb;
  color: #b45309;
}

.severity-btn.sev-low.active {
  border-color: #0f766e;
  background-color: #f0fdfa;
  color: var(--elder-brand-text);
}

.sev-label {
  font-size: var(--elder-scale-body);
  font-weight: 700;
}

.sev-hint {
  font-size: var(--elder-scale-small);
  opacity: 0.9;
}

.field-label {
  font-size: var(--elder-scale-body);
  font-weight: 700;
  color: #1e293b;
  margin-top: 0.25rem;
}

.large-input,
.large-textarea {
  width: 100%;
  box-sizing: border-box;
  font: inherit;
  font-size: var(--elder-scale-body);
  padding: 0.75rem 0.85rem;
  border: 2px solid #94a3b8;
  border-radius: 12px;
  background: #ffffff;
  color: #0f172a;
}

.large-input {
  min-height: var(--elder-touch-min);
}

.large-input:focus-visible,
.large-textarea:focus-visible {
  outline: 3px solid #0f766e;
  outline-offset: 2px;
}

.quick-phrases {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  margin-top: 0.25rem;
}

.phrase-title {
  font-size: var(--elder-scale-small);
  color: #475569;
  font-weight: 600;
}

.phrase-btn {
  text-align: left;
  padding: 0.65rem 0.8rem;
  border-radius: 10px;
  border: 1.5px solid #cbd5e1;
  background-color: #f8fafc;
  color: #334155;
  font-size: var(--elder-scale-small);
  line-height: 1.45;
  cursor: pointer;
}

.sticky-sos-bar {
  padding: 0.75rem 1rem;
  background: rgba(255, 255, 255, 0.96);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
  border-top: 1px solid #fecaca;
  box-shadow: 0 -4px 16px rgba(15, 23, 42, 0.08);
}

.submit-sos-btn {
  width: 100%;
  min-height: var(--van-button-large-height);
  padding: 0.85rem 1rem;
  border-radius: 999px;
  border: none;
  background: var(--elder-urgent-gradient);
  color: #ffffff;
  font-size: var(--elder-scale-title);
  font-weight: 800;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.55rem;
  cursor: pointer;
  box-shadow: 0 6px 16px rgba(185, 28, 28, 0.28);
}

.submit-sos-btn:disabled {
  opacity: 0.65;
  cursor: not-allowed;
}

.receipt-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.9rem;
  padding: 1.4rem 1.15rem;
  text-align: center;
}

.receipt-icon-wrap {
  width: 76px;
  height: 76px;
  border-radius: 50%;
  background-color: #dcfce7;
  display: flex;
  align-items: center;
  justify-content: center;
}

.receipt-title {
  margin: 0;
  font-size: var(--elder-scale-hero);
  font-weight: 800;
  color: #15803d;
}

.receipt-subtitle {
  margin: 0;
  font-size: var(--elder-scale-body);
  line-height: 1.55;
  color: #334155;
}

.receipt-info {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
  padding: 0.9rem;
  border-radius: 12px;
  background-color: #f8fafc;
  border: 1px solid #e2e8f0;
  text-align: left;
}

.receipt-row {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 0.25rem 0.75rem;
  font-size: var(--elder-scale-body);
  color: #475569;
}

.receipt-row strong {
  min-width: 0;
  color: #0f172a;
  text-align: right;
  word-break: break-word;
}

.text-danger {
  color: var(--elder-urgent-text) !important;
}

.text-brand {
  color: var(--elder-brand-text) !important;
}

.contact-box {
  width: 100%;
  padding: 0.75rem 0.9rem;
  border-radius: 10px;
  background-color: #fffbeb;
  border: 1px solid #fde68a;
  color: #92400e;
  font-size: var(--elder-scale-body);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.5rem;
}

.contact-tel-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 0.35rem;
  padding: 0.35rem 1rem;
  border-radius: 999px;
  background: #ffffff;
  border: 1.5px solid #d97706;
  color: #92400e;
  font-size: var(--elder-scale-body);
  font-weight: 700;
  text-decoration: none;
}

.receipt-actions {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
  margin-top: 0.25rem;
}

.empty-elder-box {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  padding: 1.25rem;
}

.empty-title {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.empty-desc {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: #475569;
  line-height: 1.5;
}
</style>
