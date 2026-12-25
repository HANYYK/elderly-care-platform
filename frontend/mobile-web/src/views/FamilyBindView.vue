<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { showFailToast, showSuccessToast } from 'vant';
import {
  BindStatusLabelMap,
  FamilyRelationTypeLabelMap,
  type FamilyRelationVO,
} from '@shared/index';
import {
  applyFamilyBindingApi,
  listMyFamilyBindingsApi,
  unbindFamilyBindingApi,
} from '@/api/familyBinding';
import { useMobileAuthStore } from '@/stores/auth';
import { openConfirmDialog } from '@/utils/dialog';

const router = useRouter();
const authStore = useMobileAuthStore();

const isFamily = computed(() => authStore.isFamilyPort);

const loading = ref(false);
const submitting = ref(false);
const bindings = ref<FamilyRelationVO[]>([]);

const RELATION_OPTIONS = [
  { code: 'SON', label: '儿子' },
  { code: 'DAUGHTER', label: '女儿' },
  { code: 'SPOUSE', label: '配偶' },
  { code: 'OTHER', label: '其他亲属' },
];

const form = reactive({
  elderCode: '',
  relationType: 'SON',
  isPrimary: false,
});

function statusTagType(status: string): 'warning' | 'success' | 'danger' | 'default' {
  if (status === 'PENDING') return 'warning';
  if (status === 'APPROVED') return 'success';
  if (status === 'REJECTED') return 'danger';
  return 'default';
}

async function loadMyBindings() {
  if (!isFamily.value) return;
  loading.value = true;
  try {
    const res = await listMyFamilyBindingsApi();
    bindings.value = res.data;
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
  }
}

async function handleSubmit() {
  if (submitting.value) return;
  const code = form.elderCode.trim();
  if (!code) {
    showFailToast('请输入老人档案编号');
    return;
  }
  submitting.value = true;
  try {
    await applyFamilyBindingApi({
      elderCode: code,
      relationType: form.relationType,
      isPrimary: form.isPrimary ? 1 : 0,
    });
    showSuccessToast('绑定申请已提交，等待社区审核');
    form.elderCode = '';
    form.isPrimary = false;
    await loadMyBindings();
  } catch {
    // 统一由拦截器提示
  } finally {
    submitting.value = false;
  }
}

async function handleUnbind(item: FamilyRelationVO) {
  try {
    await openConfirmDialog({
      title: '解除绑定',
      message: `确定解除与「${item.elderName}」的绑定关系吗？解除后将无法代为预约服务。`,
      confirmButtonText: '确定解除',
      cancelButtonText: '取消',
      confirmButtonColor: '#b91c1c',
    });
    await unbindFamilyBindingApi(item.id);
    showSuccessToast('已解除绑定');
    await loadMyBindings();
  } catch {
    // 取消解除
  }
}

onMounted(loadMyBindings);
</script>

<template>
  <div class="family-page">
    <section v-if="!isFamily" class="elder-card notice-card">
      <p class="notice-text">仅家属账号可提交老人绑定申请与查看绑定关系。</p>
      <van-button type="primary" block round size="large" @click="router.replace('/profile')">
        返回我的
      </van-button>
    </section>

    <template v-else>
      <section class="elder-card form-card">
        <h2 class="elder-section-heading section-title">申请绑定老人</h2>
        <p class="section-tip">可向老人或社区工作人员索取编号</p>

        <div class="field-group">
          <label class="field-label" for="elder-code-input">老人档案编号</label>
          <input
            id="elder-code-input"
            v-model="form.elderCode"
            type="text"
            class="elder-input"
            placeholder="例如：ELD20260003"
            maxlength="32"
            autocapitalize="characters"
            autocorrect="off"
            spellcheck="false"
            enterkeyhint="done"
          />
        </div>

        <div class="field-group">
          <span class="field-label">与老人亲属关系</span>
          <div class="relation-grid" role="radiogroup" aria-label="亲属关系">
            <button
              v-for="opt in RELATION_OPTIONS"
              :key="opt.code"
              type="button"
              class="relation-btn touch-target"
              :class="{ active: form.relationType === opt.code }"
              @click="form.relationType = opt.code"
            >
              {{ opt.label }}
            </button>
          </div>
        </div>

        <div class="switch-row">
          <div>
            <div class="switch-title">申请设为第一联系人</div>
            <div class="switch-sub">审核通过后社区优先联系您沟通照护事宜</div>
          </div>
          <van-switch v-model="form.isPrimary" size="26px" active-color="var(--elder-brand)" />
        </div>

        <van-button
          type="primary"
          size="large"
          block
          round
          :loading="submitting"
          class="submit-btn"
          @click="handleSubmit"
        >
          提交绑定申请
        </van-button>
      </section>

      <section class="list-section">
        <div class="list-head">
          <h2 class="elder-section-heading section-title">我的绑定记录</h2>
          <span class="list-count">共 {{ bindings.length }} 条</span>
        </div>

        <van-skeleton title :row="3" :loading="loading">
          <div v-if="bindings.length === 0" class="elder-card empty-box">
            <van-empty description="暂无绑定申请">
              <template #image>
                <svg viewBox="0 0 120 100" width="96" height="80" fill="none" aria-hidden="true">
                  <circle cx="60" cy="50" r="38" fill="#e7f1f0" />
                  <circle cx="52" cy="43" r="9" fill="#ffffff" stroke="#0f766e" stroke-width="2.5" />
                  <path d="M36 68C36 59 43 53 52 53C61 53 68 59 68 68" stroke="#0f766e" stroke-width="2.5" stroke-linecap="round" />
                  <circle cx="76" cy="46" r="7" fill="#ffffff" stroke="#0f766e" stroke-width="2.5" />
                  <path d="M68 66C69 60 72 56 77 56C82 56 86 60 87 66" stroke="#0f766e" stroke-width="2.5" stroke-linecap="round" />
                </svg>
              </template>
            </van-empty>
          </div>
          <div v-else class="binding-list">
            <article v-for="item in bindings" :key="item.id" class="elder-card binding-card">
              <div class="card-top">
                <div>
                  <div class="elder-name-row">
                    <h3 class="elder-name">{{ item.elderName }}</h3>
                    <van-tag v-if="item.isPrimary === 1" type="primary" plain size="medium">
                      第一联系人
                    </van-tag>
                  </div>
                  <div class="elder-code">档案号：{{ item.elderCode }}</div>
                </div>
                <van-tag :type="statusTagType(item.bindStatus)" size="large">
                  {{ BindStatusLabelMap[item.bindStatus] ?? item.bindStatus }}
                </van-tag>
              </div>

              <div class="meta-rows">
                <div class="meta-item">
                  <span class="meta-label">亲属关系</span>
                  <span class="meta-val">
                    {{ FamilyRelationTypeLabelMap[item.relationType] ?? item.relationType }}
                  </span>
                </div>
                <div class="meta-item">
                  <span class="meta-label">所属社区</span>
                  <span class="meta-val">{{ item.communityName || '-' }}</span>
                </div>
                <div class="meta-item">
                  <span class="meta-label">居住地址</span>
                  <span class="meta-val">{{ item.elderAddress || '-' }}</span>
                </div>
                <div v-if="item.reviewRemark" class="meta-item">
                  <span class="meta-label">审核说明</span>
                  <span class="meta-val">{{ item.reviewRemark }}</span>
                </div>
              </div>

              <div v-if="item.bindStatus === 'APPROVED'" class="card-actions">
                <van-button
                  type="primary"
                  plain
                  round
                  class="action-btn"
                  @click="router.push({ path: '/booking', query: { elderId: String(item.elderId) } })"
                >
                  为老人预约服务
                </van-button>
                <van-button
                  type="danger"
                  plain
                  round
                  class="action-btn"
                  @click="handleUnbind(item)"
                >
                  解除绑定
                </van-button>
              </div>
            </article>
          </div>
        </van-skeleton>
      </section>
    </template>
  </div>
</template>

<style scoped>
.family-page {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.notice-card {
  display: flex;
  flex-direction: column;
  gap: 1rem;
  text-align: center;
}

.notice-text {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
}

.form-card {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.section-title {
  margin: 0;
}

.section-tip {
  margin: 0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.field-group {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.field-label {
  font-size: var(--elder-scale-body);
  font-weight: 600;
  color: var(--elder-text-primary);
}

.elder-input {
  width: 100%;
  min-block-size: var(--elder-touch-min);
  padding: 0.65rem 0.9rem;
  border: 1.5px solid var(--elder-border);
  border-radius: 10px;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-primary);
  background-color: #ffffff;
}

.elder-input:focus {
  outline: none;
  border-color: var(--elder-brand);
}

.relation-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.6rem;
}

.relation-btn {
  border: 1.5px solid var(--elder-border);
  border-radius: 10px;
  background-color: #ffffff;
  color: var(--elder-text-primary);
  font-size: var(--elder-scale-body);
  font-weight: 600;
  cursor: pointer;
}

.relation-btn.active {
  border-color: var(--elder-brand);
  background-color: var(--elder-brand-soft);
  color: var(--elder-brand-text);
}

.switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.85rem;
  padding-top: 0.2rem;
}

.switch-title {
  font-size: var(--elder-scale-body);
  font-weight: 600;
}

.switch-sub {
  margin-top: 0.15rem;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.submit-btn {
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.list-section {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.list-head {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.35rem 0.75rem;
}

.list-count {
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.empty-box {
  text-align: center;
  color: var(--elder-text-muted);
  font-size: var(--elder-scale-body);
}

.binding-list {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.binding-card {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.card-top {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.45rem 0.75rem;
}

.elder-name-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.45rem;
}

.elder-name {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.elder-code {
  margin-top: 0.2rem;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.meta-rows {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  border-top: 1px solid #f1f5f9;
  padding-top: 0.65rem;
}

.meta-item {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 0.25rem 0.75rem;
  font-size: var(--elder-scale-body);
}

.meta-label {
  color: var(--elder-text-muted);
  flex-shrink: 0;
}

.meta-val {
  min-width: 0;
  color: var(--elder-text-primary);
  font-weight: 500;
  text-align: right;
  word-break: break-word;
}

.card-actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.6rem;
  padding-top: 0.2rem;
}

.action-btn {
  font-size: var(--elder-scale-body);
  font-weight: 600;
}
</style>
