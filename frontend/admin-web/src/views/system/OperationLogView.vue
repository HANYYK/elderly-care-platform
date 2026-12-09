<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { Refresh, Search } from '@element-plus/icons-vue';
import type { OperationLogVO } from '@shared/index';
import { pageOperationLogsApi } from '@/api/log';

const MODULE_OPTIONS = [
  '认证模块',
  '用户管理',
  '角色管理',
  '老人档案',
  '家属绑定',
  '需求评估',
  '服务项目',
  '服务人员',
  '技能字典',
  '排班管理',
  '服务订单',
  '服务执行',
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

function methodTagType(method: string): 'primary' | 'success' | 'warning' | 'danger' | 'info' {
  const upper = (method || '').toUpperCase();
  if (upper === 'POST') return 'success';
  if (upper === 'PUT' || upper === 'PATCH') return 'warning';
  if (upper === 'DELETE') return 'danger';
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
  <div class="page-wrap">
    <section class="toolbar-card yilin-card">
      <div class="filter-row">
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

        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>
    </section>

    <section class="table-card yilin-card">
      <el-table v-loading="loading" :data="tableData" stripe style="width: 100%">
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="expand-detail">
              <el-descriptions :column="2" border size="small">
                <el-descriptions-item label="请求 URI">
                  {{ row.requestUri || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="客户端 IP">
                  {{ row.ip || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="执行耗时">
                  {{ row.costMs ?? 0 }} ms
                </el-descriptions-item>
                <el-descriptions-item label="操作结果">
                  <el-tag :type="row.success === 1 ? 'success' : 'danger'" size="small">
                    {{ row.success === 1 ? '成功' : '失败' }}
                  </el-tag>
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

        <el-table-column prop="createTime" label="操作时间" width="168" />
        <el-table-column prop="module" label="所属模块" width="110">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ row.module }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="action" label="操作描述" min-width="160" show-overflow-tooltip />
        <el-table-column prop="username" label="操作账号" width="110">
          <template #default="{ row }">{{ row.username || '-' }}</template>
        </el-table-column>
        <el-table-column prop="realName" label="操作人姓名" width="110">
          <template #default="{ row }">{{ row.realName || '-' }}</template>
        </el-table-column>
        <el-table-column prop="requestMethod" label="请求方法" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="methodTagType(row.requestMethod)" size="small" effect="light">
              {{ row.requestMethod }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="requestUri" label="请求路径" min-width="180" show-overflow-tooltip />
        <el-table-column prop="ip" label="客户端 IP" width="125">
          <template #default="{ row }">{{ row.ip || '-' }}</template>
        </el-table-column>
        <el-table-column prop="costMs" label="耗时(ms)" width="90" align="right" />
        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.success === 1 ? 'success' : 'danger'" size="small">
              {{ row.success === 1 ? '成功' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @current-change="fetchLogs"
          @size-change="handleSearch"
        />
      </div>
    </section>
  </div>
</template>

<style scoped>
.page-wrap {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.toolbar-card {
  padding: 16px 20px;
}

.filter-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.table-card {
  padding: 16px 20px;
}

.expand-detail {
  padding: 10px 20px;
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

.pagination-bar {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>
