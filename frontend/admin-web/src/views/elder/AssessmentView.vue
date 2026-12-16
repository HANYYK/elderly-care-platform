<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { Checked, InfoFilled, Refresh, WarningFilled } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import StatusDot from '@/components/StatusDot.vue';
import {
  AssessmentLevelLabelMap,
  CareLevelLabelMap,
  formatDateTime,
  LivingStatusLabelMap,
  ServiceCategoryLabelMap,
  type AssessmentVO,
  type ElderProfileVO,
  type ToneType,
} from '@shared/index';
import { pageEldersApi } from '@/api/elder';
import {
  getLatestAssessmentApi,
  listAssessmentsApi,
  submitAssessmentApi,
} from '@/api/assessment';
import { useAuthStore } from '@/stores/auth';

const authStore = useAuthStore();
const canCreate = computed(() => authStore.hasPermission('elder:assessment:create'));

const NON_MEDICAL_NOTICE = '本结果仅用于社区养老服务安排参考，不构成医学诊断或医疗建议';

const elderLoading = ref(false);
const historyLoading = ref(false);
const submitting = ref(false);

const elderList = ref<ElderProfileVO[]>([]);
const selectedElderId = ref<number | undefined>(undefined);
const activeResult = ref<AssessmentVO | null>(null);
const historyList = ref<AssessmentVO[]>([]);

const form = reactive({
  adlScore: 80,
  livingRiskScore: 15,
  socialSupportScore: 15,
  assessmentNote: '',
});

const selectedElder = computed(
  () => elderList.value.find((item) => item.id === selectedElderId.value) ?? null,
);

/** 前端实时预估综合分与分级（仅用于填报辅助预览，最终落库以服务端计算结果为准） */
const previewEvaluation = computed(() => {
  const composite = Number(
    (
      (100 - form.adlScore) * 0.5 +
      form.livingRiskScore * 0.3 +
      form.socialSupportScore * 0.2
    ).toFixed(2),
  );
  let level = 'LEVEL_1_LIGHT';
  if (form.adlScore < 40) {
    level = 'LEVEL_3_INTENSIVE';
  } else if (composite >= 45) {
    level = 'LEVEL_2_MEDIUM';
  }
  return { composite, level };
});

function levelTagType(level: string): ToneType {
  if (level === 'LEVEL_1_LIGHT') return 'success';
  if (level === 'LEVEL_2_MEDIUM') return 'warning';
  if (level === 'LEVEL_3_INTENSIVE') return 'danger';
  return 'info';
}

function levelLabel(level: string): string {
  return AssessmentLevelLabelMap[level] ?? level;
}

function serviceLabel(code: string): string {
  return ServiceCategoryLabelMap[code] ?? code;
}

async function loadElders() {
  elderLoading.value = true;
  try {
    const res = await pageEldersApi({ pageNum: 1, pageSize: 100 });
    elderList.value = res.data.records;
    if (!selectedElderId.value && elderList.value.length > 0) {
      selectedElderId.value = elderList.value[0].id;
      await loadElderAssessments(elderList.value[0].id);
    }
  } catch {
    // 统一由拦截器提示
  } finally {
    elderLoading.value = false;
  }
}

async function loadElderAssessments(elderId: number) {
  historyLoading.value = true;
  try {
    const [latestRes, listRes] = await Promise.all([
      getLatestAssessmentApi(elderId),
      listAssessmentsApi(elderId),
    ]);
    activeResult.value = latestRes.data;
    historyList.value = listRes.data;
  } catch {
    // 统一由拦截器提示
  } finally {
    historyLoading.value = false;
  }
}

async function handleElderChange(elderId: number | undefined) {
  if (!elderId) {
    activeResult.value = null;
    historyList.value = [];
    return;
  }
  await loadElderAssessments(elderId);
}

function handleResetForm() {
  form.adlScore = 80;
  form.livingRiskScore = 15;
  form.socialSupportScore = 15;
  form.assessmentNote = '';
}

async function handleSubmit() {
  if (!selectedElderId.value) {
    ElMessage.warning('请先选择需要评估的老人档案');
    return;
  }
  if (form.adlScore < 0 || form.adlScore > 100) {
    ElMessage.warning('日常活动辅助自理分必须在 0 至 100 之间');
    return;
  }
  if (form.livingRiskScore < 0 || form.livingRiskScore > 50) {
    ElMessage.warning('居家环境照护需求分必须在 0 至 50 之间');
    return;
  }
  if (form.socialSupportScore < 0 || form.socialSupportScore > 50) {
    ElMessage.warning('陪伴与社交支持需求分必须在 0 至 50 之间');
    return;
  }

  submitting.value = true;
  try {
    const res = await submitAssessmentApi(selectedElderId.value, {
      adlScore: form.adlScore,
      livingRiskScore: form.livingRiskScore,
      socialSupportScore: form.socialSupportScore,
      assessmentNote: form.assessmentNote.trim() || undefined,
    });
    activeResult.value = res.data;
    ElMessage.success('需求辅助评估已提交并生成建议方案');
    form.assessmentNote = '';
    await loadElderAssessments(selectedElderId.value);
  } catch {
    // 统一由拦截器提示
  } finally {
    submitting.value = false;
  }
}

function selectHistoryRow(row: AssessmentVO) {
  activeResult.value = row;
}

onMounted(() => {
  loadElders();
});
</script>

<template>
  <PageContainer
    title="需求辅助评估"
    description="基于日常活动自理、居家环境照护与社交支持三项维度开展社区养老需求评估（非医学诊断）"
  >
    <template #actions>
      <el-button
        :icon="Refresh"
        native-type="button"
        :loading="elderLoading"
        @click="loadElders"
      >
        刷新档案
      </el-button>
    </template>

    <el-alert
      type="warning"
      :closable="false"
      show-icon
      class="disclaimer-banner"
      title="非医学诊断声明"
      :description="NON_MEDICAL_NOTICE + '。评估结果由社区调度员用于合理安排助餐、保洁、助浴、陪诊、康复陪伴与关怀探访等社区居家服务。'"
    />

    <el-row :gutter="20" class="top-row">
      <!-- 左侧：老人选择与评估表单 -->
      <el-col :xs="24" :lg="13">
        <el-card shadow="never" class="panel-card">
          <template #header>
            <div class="card-header">
              <div class="card-title">
                <el-icon><Checked /></el-icon>
                <span id="assessment-form-heading">养老需求辅助评估录入（非医学诊断）</span>
              </div>
              <el-button
                :icon="Refresh"
                size="small"
                native-type="button"
                :loading="elderLoading"
                @click="loadElders"
              >
                刷新档案
              </el-button>
            </div>
          </template>

          <el-form
            label-position="top"
            aria-labelledby="assessment-form-heading"
            @submit.prevent="handleSubmit"
          >
            <el-form-item label="选择评估老人档案" required>
              <el-select
                v-model="selectedElderId"
                filterable
                clearable
                placeholder="输入姓名或档案编号检索老人"
                class="full-width"
                :loading="elderLoading"
                @change="handleElderChange"
              >
                <el-option
                  v-for="elder in elderList"
                  :key="elder.id"
                  :label="`${elder.name}（${elder.elderCode} · ${LivingStatusLabelMap[elder.livingStatus] ?? elder.livingStatus}）`"
                  :value="elder.id"
                />
              </el-select>
            </el-form-item>

            <div v-if="selectedElder" class="elder-summary-box">
              <span><strong>所属社区：</strong>{{ selectedElder.communityName || '-' }}</span>
              <span><strong>居住情况：</strong>{{ LivingStatusLabelMap[selectedElder.livingStatus] ?? selectedElder.livingStatus }}</span>
              <span><strong>当前照护等级：</strong>{{ CareLevelLabelMap[selectedElder.careLevel] ?? selectedElder.careLevel }}</span>
              <span><strong>常住地址：</strong>{{ selectedElder.address }}</span>
            </div>

            <el-form-item label="1. 日常活动辅助自理分（0–100 分）" required>
              <div class="slider-wrap">
                <el-slider
                  v-model="form.adlScore"
                  :min="0"
                  :max="100"
                  :step="1"
                  show-input
                  :disabled="!canCreate"
                />
                <div class="field-hint">
                  分值越高代表日常穿衣、进食、起居自理能力越好；若低于 40 分，系统优先建议三级重点照护。
                </div>
              </div>
            </el-form-item>

            <el-form-item label="2. 居家环境照护需求分（0–50 分）" required>
              <div class="slider-wrap">
                <el-slider
                  v-model="form.livingRiskScore"
                  :min="0"
                  :max="50"
                  :step="1"
                  show-input
                  :disabled="!canCreate"
                />
                <div class="field-hint">
                  评估居家地面防滑、洗浴协助、家务保洁等日常照护支持需求，分值越高表示需求越迫切。
                </div>
              </div>
            </el-form-item>

            <el-form-item label="3. 陪伴与社交支持需求分（0–50 分）" required>
              <div class="slider-wrap">
                <el-slider
                  v-model="form.socialSupportScore"
                  :min="0"
                  :max="50"
                  :step="1"
                  show-input
                  :disabled="!canCreate"
                />
                <div class="field-hint">
                  评估日常探访关怀、外出陪同、亲属照料频率等支持需求，分值越高表示越需要社区陪伴服务。
                </div>
              </div>
            </el-form-item>

            <div class="preview-strip">
              <div class="preview-item">
                <span class="preview-label">实时综合需求分预览</span>
                <strong class="preview-value">{{ previewEvaluation.composite.toFixed(2) }}</strong>
              </div>
              <div class="preview-item">
                <span class="preview-label">预估服务分级</span>
                <el-tag :type="levelTagType(previewEvaluation.level)" effect="light">
                  {{ levelLabel(previewEvaluation.level) }}
                </el-tag>
              </div>
              <div class="preview-formula">
                公式：(100 - 自理分) × 0.5 + 居家分 × 0.3 + 陪伴分 × 0.2
              </div>
            </div>

            <el-form-item label="社区服务辅助说明（可选，最多 500 字）">
              <el-input
                v-model="form.assessmentNote"
                type="textarea"
                :rows="3"
                maxlength="500"
                show-word-limit
                :disabled="!canCreate"
                placeholder="记录饮食偏好、上门时间建议、居家防滑或陪伴需求等社区服务安排要点（请勿填写医学诊断内容）"
              />
            </el-form-item>

            <div v-if="canCreate" class="form-actions">
              <el-button type="primary" native-type="submit" :loading="submitting">
                提交辅助评估并生成建议
              </el-button>
              <el-button native-type="button" :disabled="submitting" @click="handleResetForm">
                重置分值
              </el-button>
            </div>
            <el-alert
              v-else
              type="info"
              :closable="false"
              show-icon
              title="当前账号仅具备评估记录查看权限，提交新评估需由社区调度员或系统管理员操作。"
            />
          </el-form>
        </el-card>
      </el-col>

      <!-- 右侧：评估结果与建议服务展示 -->
      <el-col :xs="24" :lg="11">
        <el-card shadow="never" class="panel-card result-card">
          <template #header>
            <div class="card-header">
              <div class="card-title">
                <el-icon><InfoFilled /></el-icon>
                <span>评估结果与建议服务方案</span>
              </div>
              <el-tag v-if="activeResult" size="small" type="info">
                记录 #{{ activeResult.id }}
              </el-tag>
            </div>
          </template>

          <div
            v-loading="historyLoading"
            class="result-body"
            role="status"
            aria-live="polite"
          >
            <template v-if="activeResult">
              <div class="result-level-row">
                <div>
                  <div class="result-elder">
                    {{ activeResult.elderName }}
                    <span class="elder-code-sub">（{{ activeResult.elderCode }}）</span>
                  </div>
                  <div class="result-meta">
                    居住情况：{{ LivingStatusLabelMap[activeResult.livingStatus] ?? activeResult.livingStatus }}
                    · 评估员：{{ activeResult.assessorName }}
                  </div>
                </div>
                <el-tag
                  :type="levelTagType(activeResult.suggestedLevel)"
                  size="large"
                  effect="dark"
                  class="level-badge"
                >
                  {{ levelLabel(activeResult.suggestedLevel) }}
                </el-tag>
              </div>

              <el-descriptions :column="2" border size="small" class="score-desc">
                <el-descriptions-item label="综合需求分">
                  <strong class="composite-num">{{ Number(activeResult.compositeScore).toFixed(2) }}</strong>
                </el-descriptions-item>
                <el-descriptions-item label="评估时间">
                  {{ formatDateTime(activeResult.assessedAt) }}
                </el-descriptions-item>
                <el-descriptions-item label="日常活动自理分">
                  {{ activeResult.adlScore }} / 100
                </el-descriptions-item>
                <el-descriptions-item label="居家环境照护分">
                  {{ activeResult.livingRiskScore }} / 50
                </el-descriptions-item>
                <el-descriptions-item label="陪伴社交支持分" :span="2">
                  {{ activeResult.socialSupportScore }} / 50
                </el-descriptions-item>
              </el-descriptions>

              <div class="services-section">
                <div class="section-label">建议优先安排的社区服务分类</div>
                <div class="service-tags">
                  <el-tag
                    v-for="svc in activeResult.recommendedServiceList"
                    :key="svc"
                    type="primary"
                    effect="light"
                    size="large"
                  >
                    {{ serviceLabel(svc) }}（{{ svc }}）
                  </el-tag>
                  <span v-if="activeResult.recommendedServiceList.length === 0" class="muted-text">
                    暂无建议服务标签
                  </span>
                </div>
              </div>

              <div class="note-section">
                <div class="section-label">辅助评估说明</div>
                <div class="note-box">
                  {{ activeResult.assessmentNote || '未填写补充说明' }}
                </div>
              </div>

              <div class="disclaimer-box">
                <el-icon class="disclaimer-icon"><WarningFilled /></el-icon>
                <span>{{ activeResult.disclaimer || NON_MEDICAL_NOTICE }}</span>
              </div>
            </template>

            <el-empty
              v-else
              description="该老人暂无历史需求辅助评估记录，可在左侧录入分值并提交生成。"
            />
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 下部：该老人历史评估记录 -->
    <el-card shadow="never" class="panel-card history-card">
      <template #header>
        <div class="card-header">
          <span class="card-title">
            {{ selectedElder ? `${selectedElder.name}的历史需求辅助评估记录` : '历史需求辅助评估记录' }}
          </span>
          <span class="muted-text">共 {{ historyList.length }} 条（按评估时间倒序，点击行可切换右侧详情）</span>
        </div>
      </template>

      <el-table
        v-loading="historyLoading"
        size="default"
        :data="historyList"
        stripe
        highlight-current-row
        empty-text="暂无历史评估记录"
        @row-click="selectHistoryRow"
      >
        <el-table-column label="评估时间" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="num-tabular">{{ formatDateTime(row.assessedAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="assessorName" label="评估员" min-width="100" show-overflow-tooltip />
        <el-table-column prop="adlScore" label="自理分" width="85" align="center" />
        <el-table-column prop="livingRiskScore" label="居家分" width="85" align="center" />
        <el-table-column prop="socialSupportScore" label="陪伴分" width="85" align="center" />
        <el-table-column label="综合需求分" width="105" align="center">
          <template #default="{ row }">
            <strong class="num-tabular">{{ Number(row.compositeScore).toFixed(2) }}</strong>
          </template>
        </el-table-column>
        <el-table-column label="建议服务分级" min-width="175" show-overflow-tooltip>
          <template #default="{ row }">
            <StatusDot
              :label="levelLabel(row.suggestedLevel)"
              :tone="levelTagType(row.suggestedLevel)"
            />
          </template>
        </el-table-column>
        <el-table-column label="建议服务标签" min-width="220">
          <template #default="{ row }">
            <div class="table-service-tags">
              <el-tag
                v-for="svc in row.recommendedServiceList"
                :key="svc"
                size="small"
                effect="plain"
              >
                {{ serviceLabel(svc) }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="assessmentNote" label="辅助说明" min-width="200" show-overflow-tooltip />
      </el-table>
    </el-card>
  </PageContainer>
</template>

<style scoped>
.disclaimer-banner {
  border-radius: var(--yilin-radius-md);
}

.top-row {
  align-items: stretch;
}

.panel-card {
  border-radius: var(--yilin-radius-md);
}

.result-card {
  height: 100%;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--yilin-space-3);
}

.card-title {
  display: inline-flex;
  align-items: center;
  gap: var(--yilin-space-2);
  font-size: var(--yilin-font-lg);
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.full-width {
  width: 100%;
}

.elder-summary-box {
  display: flex;
  flex-wrap: wrap;
  gap: var(--yilin-space-2) var(--yilin-space-4);
  padding: var(--yilin-space-3) var(--yilin-space-4);
  margin-bottom: var(--yilin-space-4);
  background-color: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: var(--yilin-radius-sm);
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
}

.slider-wrap {
  width: 100%;
}

.field-hint {
  margin-top: var(--yilin-space-1);
  font-size: var(--yilin-font-xs);
  line-height: 1.5;
  color: var(--yilin-text-muted);
}

.preview-strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--yilin-space-3) var(--yilin-space-5);
  padding: var(--yilin-space-3) var(--yilin-space-4);
  margin-bottom: var(--yilin-space-4);
  background: var(--el-color-primary-light-9);
  border: 1px solid var(--el-color-primary-light-7);
  border-radius: var(--yilin-radius-sm);
}

.preview-item {
  display: inline-flex;
  align-items: center;
  gap: var(--yilin-space-2);
}

.preview-label {
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
}

.preview-value {
  font-size: var(--yilin-font-xl);
  color: var(--el-color-primary);
}

.preview-formula {
  width: 100%;
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.form-actions {
  display: flex;
  gap: var(--yilin-space-3);
  margin-top: var(--yilin-space-2);
}

.result-body {
  min-height: 360px;
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-4);
}

.result-level-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--yilin-space-3);
  padding: var(--yilin-space-3) var(--yilin-space-4);
  background-color: #f8fafc;
  border-radius: var(--yilin-radius-sm);
}

.result-elder {
  font-size: var(--yilin-font-lg);
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.elder-code-sub {
  font-size: var(--yilin-font-sm);
  font-weight: 400;
  color: var(--yilin-text-muted);
}

.result-meta {
  margin-top: var(--yilin-space-1);
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
}

.level-badge {
  flex-shrink: 0;
  font-size: var(--yilin-font-sm);
}

.composite-num {
  font-size: var(--yilin-font-lg);
  color: var(--el-color-primary);
}

.section-label {
  margin-bottom: var(--yilin-space-2);
  font-size: var(--yilin-font-sm);
  font-weight: 600;
  color: var(--yilin-text-secondary);
}

.service-tags {
  display: flex;
  flex-wrap: wrap;
  gap: var(--yilin-space-2);
}

.note-box {
  padding: var(--yilin-space-3);
  background-color: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: var(--yilin-radius-sm);
  font-size: var(--yilin-font-sm);
  line-height: 1.6;
  color: var(--yilin-text-secondary);
}

.disclaimer-box {
  margin-top: auto;
  display: flex;
  align-items: center;
  gap: var(--yilin-space-2);
  padding: var(--yilin-space-3);
  background-color: #fffbeb;
  border: 1px solid #fde68a;
  border-radius: var(--yilin-radius-sm);
  font-size: var(--yilin-font-sm);
  font-weight: 500;
  color: #92400e;
}

.disclaimer-icon {
  flex-shrink: 0;
  font-size: var(--yilin-font-lg);
  color: #d97706;
}

.table-service-tags {
  display: flex;
  flex-wrap: wrap;
  gap: var(--yilin-space-1);
}

.muted-text {
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}
</style>
