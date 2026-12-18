<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { Refresh, Search } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import FilterCard from '@/components/FilterCard.vue';
import DataTableCard from '@/components/DataTableCard.vue';
import StatusDot from '@/components/StatusDot.vue';
import { formatDateTime, type OperationLogVO, type ToneType } from '@shared/index';
import { pageOperationLogsApi } from '@/api/log';

const MODULE_OPTIONS = [
  '认证模块',
  '用户管理',
  '角色管理',
  '社区管理',
  '老人档案',
  '家属绑定',
  '需求评估',
  '服务项目',
  '服务人员',
  '技能字典',
  '排班管理',
  '服务订单',
  '服务执行',
  '文件服务',
  '应急处置',
  '站内通知',
  'auth',
  'order',
];

const loading = ref(false);
const total = ref(0);
const tableData = ref<OperationLogVO[]>([]);

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  module: '',
  username: '',
  action: '',
  dateRange: null as [string, string] | null,
  success: undefined as 0 | 1 | undefined,
});

function moduleTone(mod: string): ToneType {
  if (mod.includes('应急')) return 'danger';
  if (mod.includes('订单') || mod.includes('执行') || mod === 'order') return 'primary';
  if (mod.includes('老人') || mod.includes('评估') || mod.includes('排班')) return 'success';
  if (mod.includes('通知')) return 'warning';
  return 'info';
}

async function fetchLogs() {
  loading.value = true;
  try {
    const res = await pageOperationLogsApi({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      module: query.module.trim() || undefined,
      username: query.username.trim() || undefined,
      action: query.action.trim() || undefined,
      dateFrom: query.dateRange?.[0] || undefined,
      dateTo: query.dateRange?.[1] || undefined,
      success: query.success,
    });
    tableData.value = res.data.records;
    total.value = res.data.total;
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  query.pageNum = 1;
  fetchLogs();
}

function handleReset() {
  query.module = '';
  query.username = '';
  query.action = '';
  query.dateRange = null;
  query.success = undefined;
  query.pageNum = 1;
  fetchLogs();
}

onMounted(fetchLogs);
</script>

<template>
  <PageContainer title="操作日志" description="记录区域管理员与调度员的核心接口操作、响应耗时与执行结果">
    <FilterCard>
      <el-select
        v-model="query.module"
        placeholder="全部模块"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 150px"
        @change="handleSearch"
      >
        <el-option v-for="item in MODULE_OPTIONS" :key="item" :label="item" :value="item" />
      </el-select>

      <el-input
        v-model="query.username"
        placeholder="操作人账号"
        clearable
        style="width: 150px"
        @keyup.enter="handleSearch"
      />

      <el-input
        v-model="query.action"
        placeholder="操作描述关键词"
        clearable
        style="width: 170px"
        @keyup.enter="handleSearch"
      />

      <el-date-picker
        v-model="query.dateRange"
        type="daterange"
        value-format="YYYY-MM-DD"
        range-separator="至"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        style="width: 245px"
        @change="handleSearch"
      />

      <el-select
        v-model="query.success"
        placeholder="操作结果"
        clearable
        style="width: 120px"
        @change="handleSearch"
      >
        <el-option label="成功" :value="1" />
        <el-option label="失败" :value="0" />
      </el-select>

      <template #actions>
        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </template>
    </FilterCard>

    <DataTableCard
      :data="tableData"
      :loading="loading"
      :total="total"
      :page-sizes="[10, 20, 50, 100]"
      v-model:page-num="query.pageNum"
      v-model:page-size="query.pageSize"
      @update:page-num="fetchLogs"
      @update:page-size="handleSearch"
    >
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="expand-detail">
              <el-descriptions :column="2" border size="small">
                <el-descriptions-item label="请求 URI">
                  <span class="mono-code">{{ row.requestUri || '-' }}</span>
                </el-descriptions-item>
                <el-descriptions-item label="客户端 IP">
                  <span class="num-tabular">{{ row.ip || '-' }}</span>
                </el-descriptions-item>
                <el-descriptions-item label="执行耗时">
                  <span class="num-tabular">{{ row.costMs ?? 0 }} ms</span>
                </el-descriptions-item>
                <el-descriptions-item label="操作结果">
                  <StatusDot
                    :label="row.success === 1 ? '成功' : '失败'"
                    :tone="row.success === 1 ? 'success' : 'danger'"
                  />
                </el-descriptions-item>
                <el-descriptions-item label="异常摘要" :span="2">
                  <span :class="row.errorMsg ? 'error-msg-text' : 'muted-text'">
                    {{ row.errorMsg || '无异常信息' }}
                  </span>
                </el-descriptions-item>
              </el-descriptions>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="操作时间" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="num-tabular">{{ formatDateTime(row.createTime) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="module" label="所属模块" min-width="115" show-overflow-tooltip>
          <template #default="{ row }">
            <StatusDot :label="row.module" :tone="moduleTone(row.module)" />
          </template>
        </el-table-column>
        <el-table-column prop="action" label="操作描述" min-width="165" show-overflow-tooltip />
        <el-table-column prop="username" label="操作账号" min-width="115" show-overflow-tooltip>
          <template #default="{ row }">{{ row.username || '-' }}</template>
        </el-table-column>
        <el-table-column prop="realName" label="操作人姓名" min-width="110" show-overflow-tooltip>
          <template #default="{ row }">{{ row.realName || '-' }}</template>
        </el-table-column>
        <el-table-column prop="requestMethod" label="请求方法" width="96" align="center">
          <template #default="{ row }">
            <span class="method-badge">{{ row.requestMethod }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="requestUri" label="请求路径" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono-code">{{ row.requestUri }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="ip" label="客户端 IP" width="130" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="num-tabular">{{ row.ip || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="costMs" label="耗时(ms)" width="90" align="right">
          <template #default="{ row }">
            <span class="num-tabular">{{ row.costMs ?? 0 }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" min-width="100">
          <template #default="{ row }">
            <StatusDot
              :label="row.success === 1 ? '成功' : '失败'"
              :tone="row.success === 1 ? 'success' : 'danger'"
            />
          </template>
        </el-table-column>
    </DataTableCard>
  </PageContainer>
</template>

<style scoped>
.expand-detail {
  padding: var(--yilin-space-3) var(--yilin-space-5);
  background-color: #f8fafc;
}

.error-msg-text {
  color: #dc2626;
  white-space: pre-wrap;
  word-break: break-word;
}

.muted-text {
  color: var(--yilin-text-muted);
}

.method-badge {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 4px;
  background-color: #f1f5f9;
  color: var(--yilin-text-secondary);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 11px;
  font-weight: 600;
}
</style>
