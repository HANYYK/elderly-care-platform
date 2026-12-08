<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { Refresh, Search, View } from '@element-plus/icons-vue';
import {
  OrderStatusLabelMap,
  RoleCode,
  ServiceCategoryLabelMap,
  ShiftSlotLabelMap,
  type CommunityInfo,
  type OrderDetailVO,
  type OrderVO,
} from '@shared/index';
import { getOrderDetailApi, pageOrdersApi } from '@/api/order';
import { listCommunitiesApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';

const authStore = useAuthStore();
const isAdmin = computed(() => authStore.roles.includes(RoleCode.ADMIN));

const loading = ref(false);
const detailLoading = ref(false);
const drawerVisible = ref(false);
const total = ref(0);
const tableData = ref<OrderVO[]>([]);
const communityList = ref<CommunityInfo[]>([]);
const detailData = ref<OrderDetailVO | null>(null);

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  orderStatus: '',
  communityId: undefined as number | undefined,
  dateRange: null as [string, string] | null,
});

function statusTagType(status: string): 'primary' | 'success' | 'warning' | 'danger' | 'info' {
  if (status === 'COMPLETED' || status === 'EVALUATED') return 'success';
  if (status === 'PENDING_REVIEW' || status === 'PENDING_DISPATCH' || status === 'PENDING_CONFIRM') {
    return 'warning';
  }
  if (status === 'REVIEW_REJECTED' || status === 'CANCELLED') return 'danger';
  if (status === 'IN_SERVICE' || status === 'ACCEPTED' || status === 'DISPATCHED') return 'primary';
  return 'info';
}

async function loadCommunities() {
  if (!isAdmin.value) return;
  const res = await listCommunitiesApi();
  communityList.value = res.data;
}

async function fetchOrders() {
  loading.value = true;
  try {
    const res = await pageOrdersApi({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword.trim() || undefined,
      orderStatus: query.orderStatus || undefined,
      communityId: isAdmin.value ? query.communityId : undefined,
      dateFrom: query.dateRange?.[0] || undefined,
      dateTo: query.dateRange?.[1] || undefined,
    });
    tableData.value = res.data.records;
    total.value = res.data.total;
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  query.pageNum = 1;
  fetchOrders();
}

function handleReset() {
  query.keyword = '';
  query.orderStatus = '';
  query.communityId = undefined;
  query.dateRange = null;
  query.pageNum = 1;
  fetchOrders();
}

async function openDetailDrawer(row: OrderVO) {
  drawerVisible.value = true;
  detailLoading.value = true;
  detailData.value = null;
  try {
    const res = await getOrderDetailApi(row.id);
    detailData.value = res.data;
  } finally {
    detailLoading.value = false;
  }
}

onMounted(async () => {
  await Promise.all([loadCommunities(), fetchOrders()]);
});
</script>

<template>
  <div class="page-wrap">
    <div class="yilin-card toolbar-card">
      <div class="filter-row">
        <el-input
          v-model="query.keyword"
          placeholder="搜索订单号或老人姓名"
          clearable
          style="width: 220px"
          @keyup.enter="handleSearch"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>

        <el-select
          v-model="query.orderStatus"
          placeholder="订单状态"
          clearable
          style="width: 145px"
          @change="handleSearch"
        >
          <el-option
            v-for="(label, code) in OrderStatusLabelMap"
            :key="code"
            :label="label"
            :value="code"
          />
        </el-select>

        <el-date-picker
          v-model="query.dateRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          range-separator="至"
          start-placeholder="预约开始日"
          end-placeholder="预约结束日"
          style="width: 245px"
          @change="handleSearch"
        />

        <el-select
          v-if="isAdmin"
          v-model="query.communityId"
          placeholder="所属社区"
          clearable
          style="width: 160px"
          @change="handleSearch"
        >
          <el-option
            v-for="item in communityList"
            :key="item.id"
            :label="item.communityName"
            :value="item.id"
          />
        </el-select>

        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>
    </div>

    <div class="yilin-card table-card">
      <el-table v-loading="loading" :data="tableData" stripe style="width: 100%">
        <el-table-column prop="orderNo" label="订单编号" width="175" />
        <el-table-column label="老人与联系电话" min-width="145">
          <template #default="{ row }">
            <div class="bold-text">{{ row.elderName }}</div>
            <div class="sub-text">{{ row.contactPhone }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="communityName" label="所属社区" min-width="135" />
        <el-table-column label="预约服务项目" min-width="165">
          <template #default="{ row }">
            <div class="bold-text">{{ row.serviceItemName }}</div>
            <div class="sub-text">
              {{ ServiceCategoryLabelMap[row.serviceItemCategory] ?? row.serviceItemCategory }}
            </div>
          </template>
        </el-table-column>
        <el-table-column label="预约时间" min-width="170">
          <template #default="{ row }">
            <div>{{ row.appointmentDate }}</div>
            <div class="sub-text">
              {{ ShiftSlotLabelMap[row.appointmentSlot] ?? row.appointmentSlot }}
            </div>
          </template>
        </el-table-column>
        <el-table-column label="金额(元)" width="100" align="right">
          <template #default="{ row }">
            <span class="amount-text">¥{{ Number(row.totalAmount).toFixed(2) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="订单状态" width="125" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.orderStatus)" size="small">
              {{ OrderStatusLabelMap[row.orderStatus] ?? row.orderStatus }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="下单时间" width="165" />
        <el-table-column label="操作" width="90" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" :icon="View" @click="openDetailDrawer(row)">
              详情
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next"
          @current-change="fetchOrders"
          @size-change="handleSearch"
        />
      </div>
    </div>

    <el-drawer v-model="drawerVisible" title="服务订单详情" size="520px">
      <div v-loading="detailLoading">
        <el-descriptions v-if="detailData" :column="1" border>
          <el-descriptions-item label="订单编号">{{ detailData.orderNo }}</el-descriptions-item>
          <el-descriptions-item label="当前状态">
            <el-tag :type="statusTagType(detailData.orderStatus)" size="small">
              {{ OrderStatusLabelMap[detailData.orderStatus] ?? detailData.orderStatus }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="所属社区">{{ detailData.communityName }}</el-descriptions-item>
          <el-descriptions-item label="被服务老人">
            {{ detailData.elderName }}（档案电话：{{ detailData.elderPhone }}）
          </el-descriptions-item>
          <el-descriptions-item label="预约下单人">{{ detailData.requesterName }}</el-descriptions-item>
          <el-descriptions-item label="服务项目">
            {{ detailData.serviceItemName }}（现价 ¥{{ Number(detailData.serviceItemPrice).toFixed(2) }}）
          </el-descriptions-item>
          <el-descriptions-item label="订单金额">
            <span class="amount-text">¥{{ Number(detailData.totalAmount).toFixed(2) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="预约时段">
            {{ detailData.appointmentDate }} ·
            {{ ShiftSlotLabelMap[detailData.appointmentSlot] ?? detailData.appointmentSlot }}
          </el-descriptions-item>
          <el-descriptions-item label="上门地址">{{ detailData.serviceAddress }}</el-descriptions-item>
          <el-descriptions-item label="联系电话">{{ detailData.contactPhone }}</el-descriptions-item>
          <el-descriptions-item label="特殊说明">{{ detailData.remark || '无' }}</el-descriptions-item>
          <el-descriptions-item v-if="detailData.reviewedAt" label="审核信息">
            {{ detailData.reviewerName || '-' }} 于 {{ detailData.reviewedAt }}：
            {{ detailData.reviewRemark || '审核通过' }}
          </el-descriptions-item>
          <el-descriptions-item v-if="detailData.cancelReason" label="取消原因">
            <span class="danger-text">{{ detailData.cancelReason }}</span>
          </el-descriptions-item>
        </el-descriptions>
      </div>
    </el-drawer>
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

.pagination-bar {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}

.bold-text {
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.sub-text {
  font-size: 12px;
  color: var(--yilin-text-muted);
}

.amount-text {
  font-weight: 600;
  color: #0f766e;
}

.danger-text {
  color: #dc2626;
}
</style>
