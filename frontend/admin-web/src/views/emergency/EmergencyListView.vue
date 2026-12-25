<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Check, Finished, Refresh, Search, View } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import FilterCard from '@/components/FilterCard.vue';
import DataTableCard from '@/components/DataTableCard.vue';
import StatusDot from '@/components/StatusDot.vue';
import {
  EmergencyFilterStatusLabelMap,
  EmergencySeverityLabelMap,
  EmergencySeverityToneMap,
  EmergencyStatusLabelMap,
  EmergencyStatusToneMap,
  EmergencyTypeLabelMap,
  formatDateTime,
  RoleCode,
  type CommunityInfo,
  type EmergencyEventVO,
} from '@shared/index';
import {
  getEmergencyDetailApi,
  handleEmergencyApi,
  pageEmergenciesApi,
  resolveEmergencyApi,
} from '@/api/emergency';
import { listCommunitiesApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';

const route = useRoute();
const router = useRouter();
const authStore = useAuthStore();
const isAreaAdmin = computed(() => authStore.roles.includes(RoleCode.AREA_ADMIN));
const canHandle = computed(() => authStore.hasPermission('emergency:handle'));

const loading = ref(false);
const total = ref(0);
const tableData = ref<EmergencyEventVO[]>([]);
const communityList = ref<CommunityInfo[]>([]);
const dateRange = ref<[string, string] | null>(null);

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  eventStatus: '',
  severityLevel: '',
  communityId: undefined as number | undefined,
});

const detailVisible = ref(false);
const detailLoading = ref(false);
const detailData = ref<EmergencyEventVO | null>(null);

const resolveDialogVisible = ref(false);
const resolveSubmitting = ref(false);
const resolveTarget = ref<EmergencyEventVO | null>(null);
const resolveForm = reactive({
  resultStatus: 'RESOLVED' as 'RESOLVED' | 'FALSE_ALARM',
  handleResult: '',
});

function severityTone(level: string) {
  return EmergencySeverityToneMap[level] ?? 'info';
}

function statusTone(status: string) {
  return EmergencyStatusToneMap[status] ?? 'info';
}

function isUnresolved(status: string): boolean {
  return status === 'REPORTED' || status === 'DISPATCHED' || status === 'PROCESSING';
}

function tableRowClassName({ row }: { row: EmergencyEventVO }): string {
  if (isUnresolved(row.eventStatus) && row.severityLevel === 'HIGH') {
    return 'high-severity-row';
  }
  return '';
}

async function loadCommunities() {
  if (!isAreaAdmin.value) return;
  const res = await listCommunitiesApi();
  communityList.value = res.data;
}

async function fetchEmergencies() {
  loading.value = true;
  try {
    const [dateFrom, dateTo] = dateRange.value ?? [];
    const res = await pageEmergenciesApi({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      eventStatus: query.eventStatus || undefined,
      severityLevel: query.severityLevel || undefined,
      dateFrom: dateFrom || undefined,
      dateTo: dateTo || undefined,
      communityId: isAreaAdmin.value ? query.communityId : undefined,
    });
    tableData.value = res.data.records;
    total.value = res.data.total;
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
  }
}

function syncStatusFromRoute() {
  if (isAreaAdmin.value && Number(route.query.communityId)>0) query.communityId=Number(route.query.communityId);
  const statusParam = route.query.eventStatus;
  query.eventStatus = typeof statusParam === 'string' ? statusParam : '';
}

function handleSearch() {
  query.pageNum = 1;
  fetchEmergencies();
}

function handleReset() {
  query.eventStatus = '';
  query.severityLevel = '';
  query.communityId = undefined;
  dateRange.value = null;
  query.pageNum = 1;
  if (route.query.eventStatus) {
    // 清理 query 交由路由监听触发一次刷新，避免重复请求
    router.replace({ path: '/emergencies' });
    return;
  }
  fetchEmergencies();
}

async function openDetail(row: EmergencyEventVO) {
  detailData.value = null;
  detailVisible.value = true;
  detailLoading.value = true;
  try {
    const res = await getEmergencyDetailApi(row.id);
    detailData.value = res.data;
  } catch {
    // 统一由 http 拦截器提示
  } finally {
    detailLoading.value = false;
  }
}

const acceptingId = ref<number | null>(null);

async function handleAccept(row: EmergencyEventVO) {
  if (acceptingId.value === row.id) return;
  try {
    await ElMessageBox.confirm(
      `确认受理 ${row.elderName} 的求助（${EmergencyTypeLabelMap[row.eventType] ?? row.eventType}，编号 ${row.eventNo}）？受理后将进入处置中。`,
      '受理紧急事件',
      {
        confirmButtonText: '确认受理',
        cancelButtonText: '取消',
        type: row.severityLevel === 'HIGH' ? 'error' : 'warning',
      },
    );
  } catch {
    return;
  }

  acceptingId.value = row.id;
  try {
    await handleEmergencyApi(row.id);
    ElMessage.success('已受理该紧急事件，请尽快上门或电话核查处置');
    await fetchEmergencies();
  } catch {
    // 统一由 http 拦截器提示
  } finally {
    acceptingId.value = null;
  }
}

function openResolveDialog(row: EmergencyEventVO) {
  resolveTarget.value = row;
  resolveForm.resultStatus = 'RESOLVED';
  resolveForm.handleResult = '';
  resolveDialogVisible.value = true;
}

async function submitResolve() {
  if (!resolveTarget.value) return;
  const trimmed = resolveForm.handleResult.trim();
  if (trimmed.length < 10) {
    ElMessage.warning('请详细填写社区人工处置过程与结果（不少于 10 个字）');
    return;
  }

  resolveSubmitting.value = true;
  try {
    await resolveEmergencyApi(resolveTarget.value.id, {
      resultStatus: resolveForm.resultStatus,
      handleResult: trimmed,
    });
    ElMessage.success(resolveForm.resultStatus === 'FALSE_ALARM' ? '已标记为误报结案' : '紧急事件已处置结案');
    resolveDialogVisible.value = false;
    await fetchEmergencies();
  } catch {
    // 统一由 http 拦截器提示
  } finally {
    resolveSubmitting.value = false;
  }
}

watch(
  () => route.query.eventStatus,
  () => {
    syncStatusFromRoute();
    query.pageNum = 1;
    fetchEmergencies();
  },
);

onMounted(() => {
  syncStatusFromRoute();
  loadCommunities();
  fetchEmergencies();
});
</script>

<template>
  <PageContainer
    title="应急事件处置"
    description="未结案事件按风险从高到低排列，同级按上报先后排列"
  >
    <FilterCard>
      <el-select
        v-if="isAreaAdmin"
        v-model="query.communityId"
        placeholder="全部社区"
        clearable
        style="width: 170px"
        @change="handleSearch"
      >
        <el-option
          v-for="c in communityList"
          :key="c.id"
          :label="c.communityName"
          :value="c.id"
        />
      </el-select>

      <el-select
        v-model="query.eventStatus"
        placeholder="事件状态"
        clearable
        style="width: 145px"
        @change="handleSearch"
      >
        <el-option
          v-for="(label, code) in EmergencyFilterStatusLabelMap"
          :key="code"
          :label="label"
          :value="code"
        />
      </el-select>

      <el-select
        v-model="query.severityLevel"
        placeholder="紧急程度"
        clearable
        style="width: 145px"
        @change="handleSearch"
      >
        <el-option
          v-for="(label, code) in EmergencySeverityLabelMap"
          :key="code"
          :label="label"
          :value="code"
        />
      </el-select>

      <el-date-picker
        v-model="dateRange"
        type="daterange"
        value-format="YYYY-MM-DD"
        start-placeholder="上报开始日期"
        end-placeholder="上报结束日期"
        style="width: 260px"
        @change="handleSearch"
      />

      <template #actions>
        <el-button type="primary" :icon="Search" native-type="button" @click="handleSearch">
          查询
        </el-button>
        <el-button :icon="Refresh" native-type="button" @click="handleReset">
          重置
        </el-button>
      </template>
    </FilterCard>

    <DataTableCard
      :data="tableData"
      :loading="loading"
      :total="total"
      :stripe="false"
      :row-class-name="tableRowClassName"
      empty-text="暂无紧急事件记录"
      v-model:page-num="query.pageNum"
      v-model:page-size="query.pageSize"
      @update:page-num="fetchEmergencies"
      @update:page-size="handleSearch"
    >
        <el-table-column prop="eventNo" label="事件编号" min-width="155" show-overflow-tooltip fixed="left">
          <template #default="{ row }">
            <span class="mono-code">{{ row.eventNo }}</span>
          </template>
        </el-table-column>
        <el-table-column label="紧急程度" min-width="105">
          <template #default="{ row }">
            <StatusDot
              :label="EmergencySeverityLabelMap[row.severityLevel] ?? row.severityLevel"
              :tone="severityTone(row.severityLevel)"
            />
          </template>
        </el-table-column>
        <el-table-column label="处置状态" min-width="100">
          <template #default="{ row }">
            <StatusDot
              :label="EmergencyStatusLabelMap[row.eventStatus] ?? row.eventStatus"
              :tone="statusTone(row.eventStatus)"
            />
          </template>
        </el-table-column>
        <el-table-column label="事件类型" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">
            {{ row.eventTypeLabel || EmergencyTypeLabelMap[row.eventType] || row.eventType }}
          </template>
        </el-table-column>
        <el-table-column v-if="isAreaAdmin" prop="communityName" label="所属社区" min-width="135" show-overflow-tooltip />
        <el-table-column label="涉事老人" min-width="145" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="cell-primary">{{ row.elderName }}</div>
            <div class="cell-sub num-tabular">{{ row.elderPhone || row.elderCode }}</div>
          </template>
        </el-table-column>
        <el-table-column label="上报人" min-width="130" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="cell-primary">{{ row.reporterName }}</div>
            <div class="cell-sub num-tabular">{{ row.reporterPhone || '-' }}</div>
          </template>
        </el-table-column>

        <el-table-column label="受理人" min-width="100" show-overflow-tooltip>
          <template #default="{ row }">
            {{ row.handlerName || '-' }}
          </template>
        </el-table-column>
        <el-table-column label="上报时间" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="num-tabular">{{ formatDateTime(row.createTime) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="145" fixed="right">
          <template #default="{ row }">
            <div class="action-btns">
              <el-button link type="primary" :icon="View" @click="openDetail(row)">
                详情
              </el-button>
              <el-button
                v-if="canHandle && row.eventStatus === 'REPORTED'"
                link
                type="primary"
                :icon="Check"
                :loading="acceptingId === row.id"
                @click="handleAccept(row)"
              >
                受理
              </el-button>
              <el-button
                v-if="canHandle && row.eventStatus === 'PROCESSING'"
                link
                type="primary"
                :icon="Finished"
                @click="openResolveDialog(row)"
              >
                结案
              </el-button>
            </div>
          </template>
        </el-table-column>
    </DataTableCard>

    <!-- 详情弹窗 -->
    <el-dialog v-model="detailVisible" title="紧急事件详情" width="640px" destroy-on-close>
      <div v-loading="detailLoading">
        <el-descriptions v-if="detailData" :column="2" border>
          <el-descriptions-item label="事件编号">
            <span class="mono-code">{{ detailData.eventNo }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="所属社区">{{ detailData.communityName }}</el-descriptions-item>
          <el-descriptions-item label="紧急程度">
            <StatusDot
              :label="EmergencySeverityLabelMap[detailData.severityLevel] ?? detailData.severityLevel"
              :tone="severityTone(detailData.severityLevel)"
            />
          </el-descriptions-item>
          <el-descriptions-item label="当前状态">
            <StatusDot
              :label="EmergencyStatusLabelMap[detailData.eventStatus] ?? detailData.eventStatus"
              :tone="statusTone(detailData.eventStatus)"
            />
          </el-descriptions-item>
          <el-descriptions-item label="涉事老人">
            {{ detailData.elderName }}（{{ detailData.elderCode }}）
          </el-descriptions-item>
          <el-descriptions-item label="老人电话">{{ detailData.elderPhone || '-' }}</el-descriptions-item>
          <el-descriptions-item label="上报人">{{ detailData.reporterName }}</el-descriptions-item>
          <el-descriptions-item label="上报人电话">{{ detailData.reporterPhone || '-' }}</el-descriptions-item>
          <el-descriptions-item label="上报时间">
            <span class="num-tabular">{{ formatDateTime(detailData.createTime) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="事件类型" :span="2">
            {{ detailData.eventTypeLabel }}
          </el-descriptions-item>
          <el-descriptions-item label="发生地点" :span="2">
            {{ detailData.locationText }}
          </el-descriptions-item>
          <el-descriptions-item label="情况说明" :span="2">
            {{ detailData.description }}
          </el-descriptions-item>
          <el-descriptions-item label="受理人">{{ detailData.handlerName || '暂未受理' }}</el-descriptions-item>
          <el-descriptions-item label="受理时间">
            <span class="num-tabular">{{ formatDateTime(detailData.handledAt) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="结案时间" :span="2">
            <span class="num-tabular">
              {{ detailData.resolvedAt ? formatDateTime(detailData.resolvedAt) : '尚未结案' }}
            </span>
          </el-descriptions-item>
          <el-descriptions-item label="处置过程与结果" :span="2">
            {{ detailData.handleResult || '暂无处置结案记录' }}
          </el-descriptions-item>
        </el-descriptions>
        <p v-if="detailData" class="detail-audit-note">
          应急记录受审计留痕保护，不可删除。
        </p>
      </div>
      <template #footer>
        <el-button native-type="button" @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 结案弹窗 -->
    <el-dialog v-model="resolveDialogVisible" title="紧急事件结案归档" width="540px" destroy-on-close>
      <div v-if="resolveTarget" class="resolve-summary">
        <div><strong>事件编号：</strong>{{ resolveTarget.eventNo }}</div>
        <div>
          <strong>涉事老人：</strong>{{ resolveTarget.elderName }}（{{ resolveTarget.locationText }}）
        </div>
      </div>

      <el-form label-position="top" @submit.prevent="submitResolve">
        <el-form-item label="结案结论" required>
          <el-radio-group v-model="resolveForm.resultStatus">
            <el-radio value="RESOLVED">已处置结案</el-radio>
            <el-radio value="FALSE_ALARM">确认为误报</el-radio>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="社区人工处置过程与结果（必填，不少于 10 个字）" required>
          <el-input
            v-model="resolveForm.handleResult"
            type="textarea"
            :rows="4"
            maxlength="500"
            show-word-limit
            placeholder="请记录上门核查情况、联系家属进展、现场采取的安全措施及结案结果（至少 10 个字）"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button native-type="button" :disabled="resolveSubmitting" @click="resolveDialogVisible = false">
          取消
        </el-button>
        <el-button type="primary" :loading="resolveSubmitting" @click="submitResolve">
          确认结案归档
        </el-button>
      </template>
    </el-dialog>
  </PageContainer>
</template>

<style scoped>
.cell-primary {
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.cell-sub {
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.action-btns {
  display: flex;
  align-items: center;
  gap: var(--yilin-space-2);
}

.resolve-summary {
  padding: var(--yilin-space-3) var(--yilin-space-4);
  margin-bottom: var(--yilin-space-4);
  background-color: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: var(--yilin-radius-sm);
  font-size: var(--yilin-font-sm);
  line-height: 1.7;
  color: var(--yilin-text-secondary);
}

.detail-audit-note {
  margin: var(--yilin-space-3) 0 0;
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-muted);
}

:deep(.high-severity-row > td) {
  background-color: #fef2f2 !important;
}

:deep(.high-severity-row > td:first-child) {
  box-shadow: inset 4px 0 0 #dc2626;
}
</style>
