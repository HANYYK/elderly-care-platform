<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { BellFilled, Check, Finished, Refresh, Search, View } from '@element-plus/icons-vue';
import {
  EmergencySeverityLabelMap,
  EmergencyStatusLabelMap,
  EmergencyTypeLabelMap,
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

const authStore = useAuthStore();
const isAdmin = computed(() => authStore.roles.includes(RoleCode.ADMIN));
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

function severityTagType(level: string): 'danger' | 'warning' | 'info' {
  if (level === 'HIGH') return 'danger';
  if (level === 'MEDIUM') return 'warning';
  return 'info';
}

function statusTagType(status: string): 'danger' | 'warning' | 'primary' | 'success' | 'info' {
  if (status === 'REPORTED') return 'danger';
  if (status === 'DISPATCHED') return 'warning';
  if (status === 'PROCESSING') return 'primary';
  if (status === 'RESOLVED') return 'success';
  return 'info';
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
  if (!isAdmin.value) return;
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
      communityId: isAdmin.value ? query.communityId : undefined,
    });
    tableData.value = res.data.records;
    total.value = res.data.total;
  } finally {
    loading.value = false;
  }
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
  fetchEmergencies();
}

async function openDetail(row: EmergencyEventVO) {
  detailVisible.value = true;
  detailLoading.value = true;
  try {
    const res = await getEmergencyDetailApi(row.id);
    detailData.value = res.data;
  } finally {
    detailLoading.value = false;
  }
}

async function handleAccept(row: EmergencyEventVO) {
  try {
    await ElMessageBox.confirm(
      `确认立即受理老人【${row.elderName}】的紧急求助（编号 ${row.eventNo}，${EmergencyTypeLabelMap[row.eventType] ?? row.eventType}）？受理后状态将流转为“处置中”。`,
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

  await handleEmergencyApi(row.id);
  ElMessage.success('已受理该紧急事件，请尽快上门或电话核查处置');
  await fetchEmergencies();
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
  } finally {
    resolveSubmitting.value = false;
  }
}

onMounted(() => {
  loadCommunities();
  fetchEmergencies();
});
</script>

<template>
  <div class="emergency-list-page">
    <el-alert
      type="error"
      :closable="false"
      show-icon
      title="社区应急处置台（未结案事件按高危优先 + 上报时间升序排列；所有记录受审计留痕保护，不可删除）"
    />

    <el-card shadow="never" class="panel-card">
      <div class="toolbar">
        <div class="filters">
          <el-select
            v-if="isAdmin"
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
              v-for="(label, code) in EmergencyStatusLabelMap"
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

          <el-button type="primary" :icon="Search" native-type="button" @click="handleSearch">
            查询
          </el-button>
          <el-button :icon="Refresh" native-type="button" @click="handleReset">
            重置
          </el-button>
        </div>
      </div>

      <el-table
        v-loading="loading"
        :data="tableData"
        border
        :row-class-name="tableRowClassName"
        empty-text="暂无紧急事件记录"
      >
        <el-table-column prop="eventNo" label="事件编号" width="175" fixed="left" />
        <el-table-column label="紧急程度" width="115" align="center">
          <template #default="{ row }">
            <el-tag
              :type="severityTagType(row.severityLevel)"
              :effect="row.severityLevel === 'HIGH' ? 'dark' : 'light'"
            >
              <el-icon v-if="row.severityLevel === 'HIGH'" style="margin-right: 2px">
                <BellFilled />
              </el-icon>
              {{ EmergencySeverityLabelMap[row.severityLevel] ?? row.severityLevel }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="处置状态" width="105" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.eventStatus)" size="small">
              {{ EmergencyStatusLabelMap[row.eventStatus] ?? row.eventStatus }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="事件类型" width="120">
          <template #default="{ row }">
            {{ row.eventTypeLabel || EmergencyTypeLabelMap[row.eventType] || row.eventType }}
          </template>
        </el-table-column>
        <el-table-column v-if="isAdmin" prop="communityName" label="所属社区" width="145" />
        <el-table-column label="涉事老人" width="150">
          <template #default="{ row }">
            <div class="cell-primary">{{ row.elderName }}</div>
            <div class="cell-sub">{{ row.elderPhone || row.elderCode }}</div>
          </template>
        </el-table-column>
        <el-table-column label="上报人" width="135">
          <template #default="{ row }">
            <div class="cell-primary">{{ row.reporterName }}</div>
            <div class="cell-sub">{{ row.reporterPhone || '-' }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="locationText" label="发生地点" min-width="180" show-overflow-tooltip />
        <el-table-column prop="description" label="情况说明" min-width="200" show-overflow-tooltip />
        <el-table-column label="受理人" width="105">
          <template #default="{ row }">
            {{ row.handlerName || '-' }}
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="上报时间" width="170" />
        <el-table-column label="操作" width="210" fixed="right">
          <template #default="{ row }">
            <div class="action-btns">
              <el-button link type="primary" :icon="View" @click="openDetail(row)">
                详情
              </el-button>
              <el-button
                v-if="canHandle && (row.eventStatus === 'REPORTED' || row.eventStatus === 'DISPATCHED')"
                link
                type="danger"
                :icon="Check"
                @click="handleAccept(row)"
              >
                受理
              </el-button>
              <el-button
                v-if="canHandle && row.eventStatus === 'PROCESSING'"
                link
                type="success"
                :icon="Finished"
                @click="openResolveDialog(row)"
              >
                结案
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrap">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @current-change="fetchEmergencies"
          @size-change="handleSearch"
        />
      </div>
    </el-card>

    <!-- 详情弹窗 -->
    <el-dialog v-model="detailVisible" title="紧急事件详情" width="640px" destroy-on-close>
      <div v-loading="detailLoading">
        <el-descriptions v-if="detailData" :column="2" border>
          <el-descriptions-item label="事件编号">{{ detailData.eventNo }}</el-descriptions-item>
          <el-descriptions-item label="所属社区">{{ detailData.communityName }}</el-descriptions-item>
          <el-descriptions-item label="紧急程度">
            <el-tag
              :type="severityTagType(detailData.severityLevel)"
              :effect="detailData.severityLevel === 'HIGH' ? 'dark' : 'light'"
            >
              {{ EmergencySeverityLabelMap[detailData.severityLevel] ?? detailData.severityLevel }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="当前状态">
            <el-tag :type="statusTagType(detailData.eventStatus)">
              {{ EmergencyStatusLabelMap[detailData.eventStatus] ?? detailData.eventStatus }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="涉事老人">
            {{ detailData.elderName }}（{{ detailData.elderCode }}）
          </el-descriptions-item>
          <el-descriptions-item label="老人电话">{{ detailData.elderPhone || '-' }}</el-descriptions-item>
          <el-descriptions-item label="上报人">{{ detailData.reporterName }}</el-descriptions-item>
          <el-descriptions-item label="上报时间">{{ detailData.createTime }}</el-descriptions-item>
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
          <el-descriptions-item label="受理时间">{{ detailData.handledAt || '-' }}</el-descriptions-item>
          <el-descriptions-item label="结案时间" :span="2">
            {{ detailData.resolvedAt || '尚未结案' }}
          </el-descriptions-item>
          <el-descriptions-item label="处置过程与结果" :span="2">
            {{ detailData.handleResult || '暂无处置结案记录' }}
          </el-descriptions-item>
        </el-descriptions>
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
            <el-radio value="RESOLVED">已处置结案（RESOLVED）</el-radio>
            <el-radio value="FALSE_ALARM">确认为误报（FALSE_ALARM）</el-radio>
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
  </div>
</template>

<style scoped>
.emergency-list-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.panel-card {
  border-radius: 10px;
}

.toolbar {
  margin-bottom: 16px;
}

.filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.cell-primary {
  font-weight: 600;
  color: #0f172a;
}

.cell-sub {
  font-size: 12px;
  color: #64748b;
}

.action-btns {
  display: flex;
  align-items: center;
  gap: 6px;
}

.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}

.resolve-summary {
  padding: 10px 14px;
  margin-bottom: 14px;
  background-color: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  font-size: 13px;
  line-height: 1.7;
  color: #334155;
}

:deep(.high-severity-row > td) {
  background-color: #fef2f2 !important;
}

:deep(.high-severity-row > td:first-child) {
  box-shadow: inset 4px 0 0 #dc2626;
}
</style>
