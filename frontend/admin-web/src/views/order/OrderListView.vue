<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { ArrowDown, Check, Download, Promotion, Refresh, Search, Stamp, View } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import FilterCard from '@/components/FilterCard.vue';
import DataTableCard from '@/components/DataTableCard.vue';
import StatusDot from '@/components/StatusDot.vue';
import {
  DispatchStatusLabelMap,
  ExecStatusLabelMap,
  formatDateTime,
  OrderStatusLabelMap,
  OrderStatusToneMap,
  RoleCode,
  ServiceCategoryLabelMap,
  ShiftSlotLabelMap,
  type CommunityInfo,
  type EvaluationVO,
  type ExecutionRecordVO,
  type OrderDetailVO,
  type OrderVO,
  type RecommendStaffVO,
  type StaffVO,
} from '@shared/index';
import {
  acceptDispatchApi,
  confirmOrderApi,
  dispatchOrderApi,
  exportOrdersCsvApi,
  getOrderDetailApi,
  getOrderEvaluationApi,
  getOrderExecutionApi,
  pageOrdersApi,
  recommendStaffApi,
  rejectDispatchApi,
  reviewOrderApi,
} from '@/api/order';
import { pageStaffApi } from '@/api/staff';
import { listCommunitiesApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';

const route = useRoute();
const router = useRouter();
const authStore = useAuthStore();
const isAdmin = computed(() => authStore.roles.includes(RoleCode.ADMIN));
const canReview = computed(() => authStore.hasPermission('order:review'));
const canDispatch = computed(() => authStore.hasPermission('order:dispatch'));
const canExecute = computed(() => authStore.hasPermission('order:execute'));
const canConfirm = computed(() => authStore.hasPermission('order:confirm'));

const loading = ref(false);
const exporting = ref(false);
const detailLoading = ref(false);
const drawerVisible = ref(false);
const total = ref(0);
const tableData = ref<OrderVO[]>([]);
const communityList = ref<CommunityInfo[]>([]);
const detailData = ref<OrderDetailVO | null>(null);
const executionData = ref<ExecutionRecordVO | null>(null);
const evaluationData = ref<EvaluationVO | null>(null);

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  orderStatus: '',
  communityId: undefined as number | undefined,
  dateRange: null as [string, string] | null,
});

// 审核弹窗状态
const reviewDialogVisible = ref(false);
const reviewSubmitting = ref(false);
const reviewTarget = ref<OrderVO | null>(null);
const reviewForm = reactive({
  reviewPass: true,
  reviewRemark: '',
});

// 推荐派单抽屉状态
const dispatchDrawerVisible = ref(false);
const recommendLoading = ref(false);
const dispatchSubmitting = ref(false);
const dispatchTarget = ref<OrderVO | null>(null);
const recommendList = ref<RecommendStaffVO[]>([]);
const manualStaffOptions = ref<StaffVO[]>([]);
const manualStaffId = ref<number | undefined>(undefined);

// 拒单弹窗状态
const rejectDialogVisible = ref(false);
const rejectSubmitting = ref(false);
const rejectTarget = ref<OrderVO | null>(null);
const rejectReason = ref('');

function statusTone(status: string) {
  return OrderStatusToneMap[status] ?? 'info';
}

function shiftShortLabel(slot: string): string {
  if (slot === 'MORNING') return '上午班';
  if (slot === 'AFTERNOON') return '下午班';
  if (slot === 'EVENING') return '晚间班';
  return ShiftSlotLabelMap[slot] ?? slot;
}

function parseReasonBar(reason: string): { label: string; scoreText: string; percent: number } {
  const match = reason.match(/([+＋]\s*(\d+(?:\.\d+)?))/);
  const score = match ? Number(match[2]) : 20;
  const percent = Math.min(100, Math.max(12, Math.round((score / 40) * 100)));
  return {
    label: reason.replace(/[（(][+＋]\s*\d+(?:\.\d+)?分?[)）]/g, '').trim() || reason,
    scoreText: match ? `+${match[2]}分` : '',
    percent,
  };
}

function dispatchTagType(status: string): 'primary' | 'success' | 'warning' | 'danger' | 'info' {
  if (status === 'ACCEPTED') return 'success';
  if (status === 'PENDING_ACCEPT') return 'warning';
  if (status === 'REJECTED' || status === 'CANCELLED') return 'danger';
  return 'info';
}

function handleMoreAction(row: OrderVO, cmd: string) {
  if (cmd === 'reject') openRejectDialog(row);
  if (cmd === 'confirm') handleConfirmOrder(row);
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

function applyRouteQuery() {
  const statusParam = route.query.orderStatus;
  if (typeof statusParam === 'string' && statusParam in OrderStatusLabelMap) {
    query.orderStatus = statusParam;
  } else if (!statusParam) {
    query.orderStatus = '';
  }
}

function handleReset() {
  query.keyword = '';
  query.orderStatus = '';
  query.communityId = undefined;
  query.dateRange = null;
  query.pageNum = 1;
  if (route.query.orderStatus) {
    router.replace({ path: '/orders' });
  }
  fetchOrders();
}

function formatTodayYmd(): string {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}${m}${d}`;
}

async function handleExportCsv() {
  if (exporting.value) return;
  exporting.value = true;
  try {
    const blob = await exportOrdersCsvApi({
      keyword: query.keyword.trim() || undefined,
      orderStatus: query.orderStatus || undefined,
      communityId: isAdmin.value ? query.communityId : undefined,
      dateFrom: query.dateRange?.[0] || undefined,
      dateTo: query.dateRange?.[1] || undefined,
    });
    const url = URL.createObjectURL(blob);
    try {
      const link = document.createElement('a');
      link.href = url;
      link.download = `orders_${formatTodayYmd()}.csv`;
      document.body.appendChild(link);
      link.click();
      document.body.removeChild(link);
    } finally {
      URL.revokeObjectURL(url);
    }
    ElMessage.success('订单台账 CSV 导出成功');
  } catch {
    // 拦截器已统一提示错误信息
  } finally {
    exporting.value = false;
  }
}

async function openDetailDrawer(row: OrderVO) {
  drawerVisible.value = true;
  detailLoading.value = true;
  detailData.value = null;
  executionData.value = null;
  evaluationData.value = null;
  try {
    const [detailRes, execRes, evalRes] = await Promise.all([
      getOrderDetailApi(row.id),
      getOrderExecutionApi(row.id),
      getOrderEvaluationApi(row.id),
    ]);
    detailData.value = detailRes.data;
    executionData.value = execRes.data;
    evaluationData.value = evalRes.data;
  } finally {
    detailLoading.value = false;
  }
}

async function handleConfirmOrder(row: OrderVO) {
  try {
    await ElMessageBox.confirm(`确定代表用户确认订单「${row.orderNo}」已服务完成吗？`, '代确认完成', {
      confirmButtonText: '确认完成',
      cancelButtonText: '取消',
      type: 'info',
    });
    await confirmOrderApi(row.id);
    ElMessage.success('订单已确认完成');
    await fetchOrders();
  } catch {
    // 取消或拦截器提示
  }
}

function openReviewDialog(row: OrderVO) {
  reviewTarget.value = row;
  reviewForm.reviewPass = true;
  reviewForm.reviewRemark = '';
  reviewDialogVisible.value = true;
}

async function handleReviewSubmit() {
  if (!reviewTarget.value) return;
  if (!reviewForm.reviewPass && !reviewForm.reviewRemark.trim()) {
    ElMessage.warning('审核驳回时请填写驳回原因');
    return;
  }
  reviewSubmitting.value = true;
  try {
    await reviewOrderApi(reviewTarget.value.id, {
      reviewPass: reviewForm.reviewPass,
      reviewRemark: reviewForm.reviewRemark.trim() || undefined,
    });
    ElMessage.success(reviewForm.reviewPass ? '订单审核通过，已进入待派单队列' : '订单已审核驳回');
    reviewDialogVisible.value = false;
    await fetchOrders();
  } finally {
    reviewSubmitting.value = false;
  }
}

async function openDispatchDrawer(row: OrderVO) {
  dispatchTarget.value = row;
  manualStaffId.value = undefined;
  recommendList.value = [];
  dispatchDrawerVisible.value = true;
  recommendLoading.value = true;
  try {
    const [recRes, staffRes] = await Promise.all([
      recommendStaffApi(row.id),
      pageStaffApi({
        pageNum: 1,
        pageSize: 50,
        serviceStatus: 'ACTIVE',
        communityId: isAdmin.value ? row.communityId : undefined,
      }),
    ]);
    recommendList.value = recRes.data;
    manualStaffOptions.value = staffRes.data.records;
  } finally {
    recommendLoading.value = false;
  }
}

async function confirmDispatch(staffId: number, scheduleId?: number) {
  if (!dispatchTarget.value) return;
  dispatchSubmitting.value = true;
  try {
    const res = await dispatchOrderApi(dispatchTarget.value.id, { staffId, scheduleId });
    if (res.data.warning) {
      ElMessage.warning(res.data.warning);
    } else {
      ElMessage.success(`已成功派单给 ${res.data.staffName}`);
    }
    dispatchDrawerVisible.value = false;
    await fetchOrders();
  } finally {
    dispatchSubmitting.value = false;
  }
}

async function handleAcceptDispatch(row: OrderVO) {
  try {
    await ElMessageBox.confirm(`确定代表/确认接单「${row.orderNo}」吗？`, '接单确认', {
      confirmButtonText: '确认接单',
      cancelButtonText: '取消',
      type: 'info',
    });
    await acceptDispatchApi(row.id);
    ElMessage.success('已确认接单');
    await fetchOrders();
  } catch {
    // 取消或拦截器提示
  }
}

function openRejectDialog(row: OrderVO) {
  rejectTarget.value = row;
  rejectReason.value = '';
  rejectDialogVisible.value = true;
}

async function handleRejectSubmit() {
  if (!rejectTarget.value) return;
  if (!rejectReason.value.trim()) {
    ElMessage.warning('请填写拒单原因');
    return;
  }
  rejectSubmitting.value = true;
  try {
    await rejectDispatchApi(rejectTarget.value.id, { rejectReason: rejectReason.value.trim() });
    ElMessage.success('已拒单并释放排班名额，订单已退回待派单');
    rejectDialogVisible.value = false;
    await fetchOrders();
  } finally {
    rejectSubmitting.value = false;
  }
}

watch(
  () => route.query.orderStatus,
  () => {
    applyRouteQuery();
    query.pageNum = 1;
    fetchOrders();
  }
);

onMounted(async () => {
  applyRouteQuery();
  await Promise.all([loadCommunities(), fetchOrders()]);
});
</script>

<template>
  <PageContainer title="服务订单" description="全流程跟踪服务预约审核、智能辅助派单、上门履约及完工确认">
    <template #actions>
      <el-button
        v-permission="'order:view'"
        :icon="Download"
        :loading="exporting"
        @click="handleExportCsv"
      >
        导出 CSV
      </el-button>
    </template>

    <FilterCard>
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

      <template #actions>
        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </template>
    </FilterCard>

    <DataTableCard
      :data="tableData"
      :loading="loading"
      :total="total"
      v-model:page-num="query.pageNum"
      v-model:page-size="query.pageSize"
      @update:page-num="fetchOrders"
      @update:page-size="handleSearch"
    >
      <el-table-column prop="orderNo" label="订单编号" min-width="155" show-overflow-tooltip>
        <template #default="{ row }">
          <span class="mono-code">{{ row.orderNo }}</span>
        </template>
      </el-table-column>
      <el-table-column label="老人与电话" min-width="135" show-overflow-tooltip>
        <template #default="{ row }">
          <div class="bold-text">{{ row.elderName }}</div>
          <div class="sub-text num-tabular">{{ row.contactPhone }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="communityName" label="所属社区" min-width="125" show-overflow-tooltip />
      <el-table-column label="服务项目" min-width="145" show-overflow-tooltip>
        <template #default="{ row }">
          <div class="bold-text">{{ row.serviceItemName }}</div>
          <div class="sub-text">
            {{ ServiceCategoryLabelMap[row.serviceItemCategory] ?? row.serviceItemCategory }}
          </div>
        </template>
      </el-table-column>
      <el-table-column label="预约时间" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">
          <div class="appt-cell">
            <span class="num-tabular">{{ row.appointmentDate }}</span>
            <el-tag size="small" type="info" effect="plain">
              {{ shiftShortLabel(row.appointmentSlot) }}
            </el-tag>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="金额" width="96" align="right">
        <template #default="{ row }">
          <span class="amount-text num-tabular">¥{{ Number(row.totalAmount).toFixed(2) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="订单状态" min-width="120">
        <template #default="{ row }">
          <StatusDot
            :label="OrderStatusLabelMap[row.orderStatus] ?? row.orderStatus"
            :tone="statusTone(row.orderStatus)"
          />
        </template>
      </el-table-column>
      <el-table-column label="操作" width="165" fixed="right">
          <template #default="{ row }">
            <div class="action-links">
              <el-button link type="primary" :icon="View" @click="openDetailDrawer(row)">
                详情
              </el-button>
              <el-button
                v-if="canReview && row.orderStatus === 'PENDING_REVIEW'"
                link
                type="primary"
                :icon="Stamp"
                @click="openReviewDialog(row)"
              >
                审核
              </el-button>
              <el-button
                v-else-if="canDispatch && row.orderStatus === 'PENDING_DISPATCH'"
                link
                type="primary"
                :icon="Promotion"
                @click="openDispatchDrawer(row)"
              >
                推荐派单
              </el-button>
              <el-button
                v-else-if="canExecute && row.orderStatus === 'DISPATCHED'"
                link
                type="primary"
                :icon="Check"
                @click="handleAcceptDispatch(row)"
              >
                接单
              </el-button>
              <el-button
                v-else-if="canConfirm && row.orderStatus === 'PENDING_CONFIRM'"
                link
                type="primary"
                :icon="Check"
                @click="handleConfirmOrder(row)"
              >
                代确认
              </el-button>

              <el-dropdown
                v-if="canExecute && row.orderStatus === 'DISPATCHED'"
                trigger="click"
                @command="(cmd: string) => handleMoreAction(row, cmd)"
              >
                <el-button link type="primary">
                  更多<el-icon class="el-icon--right"><ArrowDown /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="reject">拒单</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
          </template>
        </el-table-column>
    </DataTableCard>

    <!-- 订单详情与派单记录抽屉 -->
    <el-drawer v-model="drawerVisible" title="服务订单详情" size="580px" class="order-detail-drawer">
      <div v-loading="detailLoading" class="drawer-body">
        <template v-if="detailData">
          <el-descriptions :column="2" class="clean-descriptions">
            <el-descriptions-item label="订单编号">
              <span class="mono-code">{{ detailData.orderNo }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="当前状态">
              <StatusDot
                :label="OrderStatusLabelMap[detailData.orderStatus] ?? detailData.orderStatus"
                :tone="statusTone(detailData.orderStatus)"
              />
            </el-descriptions-item>
            <el-descriptions-item label="所属社区">{{ detailData.communityName }}</el-descriptions-item>
            <el-descriptions-item label="预约下单人">{{ detailData.requesterName }}</el-descriptions-item>
            <el-descriptions-item label="被服务老人">
              {{ detailData.elderName }}（{{ detailData.elderPhone }}）
            </el-descriptions-item>
            <el-descriptions-item label="联系电话">
              <span class="num-tabular">{{ detailData.contactPhone }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="服务项目">
              {{ detailData.serviceItemName }}（¥{{ Number(detailData.serviceItemPrice).toFixed(2) }}）
            </el-descriptions-item>
            <el-descriptions-item label="订单金额">
              <span class="amount-text num-tabular">¥{{ Number(detailData.totalAmount).toFixed(2) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="预约时段" :span="2">
              {{ detailData.appointmentDate }} ·
              {{ ShiftSlotLabelMap[detailData.appointmentSlot] ?? detailData.appointmentSlot }}
            </el-descriptions-item>
            <el-descriptions-item label="上门地址" :span="2">{{ detailData.serviceAddress }}</el-descriptions-item>
            <el-descriptions-item label="特殊说明" :span="2">{{ detailData.remark || '无' }}</el-descriptions-item>
            <el-descriptions-item label="出发时间">
              <span class="num-tabular">{{ formatDateTime(detailData.departTime) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="到达时间">
              <span class="num-tabular">{{ formatDateTime(detailData.checkInTime) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="路程耗时" :span="2">
              {{
                detailData.travelMinutes !== null && detailData.travelMinutes !== undefined
                  ? `${detailData.travelMinutes} 分钟`
                  : '-'
              }}
            </el-descriptions-item>
            <el-descriptions-item v-if="detailData.reviewedAt" label="审核信息" :span="2">
              {{ detailData.reviewerName || '-' }} 于 {{ formatDateTime(detailData.reviewedAt) }}：
              {{ detailData.reviewRemark || '审核通过' }}
            </el-descriptions-item>
            <el-descriptions-item v-if="detailData.cancelReason" label="取消原因" :span="2">
              <span class="danger-text">{{ detailData.cancelReason }}</span>
            </el-descriptions-item>
          </el-descriptions>

          <div class="dispatch-section">
            <h4 class="section-subtitle">派单调度记录</h4>
            <div v-if="!detailData.dispatches || detailData.dispatches.length === 0" class="empty-sub">
              暂无派单记录
            </div>
            <div v-else class="dispatch-timeline">
              <div v-for="disp in detailData.dispatches" :key="disp.id" class="disp-record-card">
                <div class="disp-record-top">
                  <span class="bold-text">{{ disp.staffName }}</span>
                  <div class="disp-badges">
                    <el-tag size="small" type="info" effect="plain">
                      推荐分 {{ Number(disp.recommendScore ?? 0).toFixed(2) }}
                    </el-tag>
                    <el-tag size="small" :type="dispatchTagType(disp.dispatchStatus)">
                      {{ DispatchStatusLabelMap[disp.dispatchStatus] || disp.dispatchStatus }}
                    </el-tag>
                  </div>
                </div>
                <div class="sub-text num-tabular">
                  派单人：{{ disp.dispatcherName }} · 派单时间：{{ formatDateTime(disp.dispatchedAt) }}
                </div>
                <div v-if="disp.respondedAt" class="sub-text num-tabular">
                  响应时间：{{ formatDateTime(disp.respondedAt) }}
                </div>
                <div v-if="disp.rejectReason" class="danger-text sub-text">
                  拒单原因：{{ disp.rejectReason }}
                </div>
              </div>
            </div>
          </div>

          <div class="dispatch-section">
            <h4 class="section-subtitle">服务执行记录</h4>
            <div v-if="!executionData" class="empty-sub">尚未开展上门服务签到</div>
            <el-timeline v-else style="padding-left: 4px; margin-top: 8px">
              <el-timeline-item hide-timestamp type="primary">
                <div class="disp-record-card">
                  <div class="disp-record-top">
                    <span class="bold-text">上门签到 · {{ executionData.staffName }}</span>
                    <div class="disp-badges">
                      <el-tag size="small" type="primary">
                        {{ ExecStatusLabelMap[executionData.execStatus] || executionData.execStatus }}
                      </el-tag>
                      <span class="sub-text num-tabular">{{ formatDateTime(executionData.checkInTime) }}</span>
                    </div>
                  </div>
                </div>
              </el-timeline-item>
              <el-timeline-item v-if="executionData.checkOutTime" hide-timestamp type="success">
                <div class="disp-record-card">
                  <div class="disp-record-top">
                    <span class="bold-text">完工签退</span>
                    <div class="disp-badges">
                      <el-tag v-if="executionData.serviceMinutes !== null" size="small" type="success">
                        服务时长 {{ executionData.serviceMinutes }} 分钟
                      </el-tag>
                      <span class="sub-text num-tabular">{{ formatDateTime(executionData.checkOutTime) }}</span>
                    </div>
                  </div>
                  <div v-if="executionData.serviceSummary" class="sub-text" style="color: #334155">
                    服务总结：{{ executionData.serviceSummary }}
                  </div>
                  <div v-if="executionData.abnormalNote" class="danger-text sub-text">
                    异常说明：{{ executionData.abnormalNote }}
                  </div>
                </div>
              </el-timeline-item>
              <el-timeline-item v-if="executionData.confirmedAt" hide-timestamp type="success">
                <div class="disp-record-card">
                  <div class="disp-record-top">
                    <span class="bold-text">用户确认完成 · {{ executionData.confirmedByName || '-' }}</span>
                    <span class="sub-text num-tabular">{{ formatDateTime(executionData.confirmedAt) }}</span>
                  </div>
                </div>
              </el-timeline-item>
            </el-timeline>
          </div>

          <div class="dispatch-section">
            <h4 class="section-subtitle">服务评价</h4>
            <div v-if="!evaluationData" class="empty-sub">暂无用户服务评价</div>
            <div v-else class="disp-record-card">
              <div class="disp-record-top">
                <span class="bold-text">评价人：{{ evaluationData.evaluatorName }}</span>
                <span class="sub-text num-tabular">{{ formatDateTime(evaluationData.createTime) }}</span>
              </div>
              <div class="eval-rates-grid">
                <div class="eval-rate-item">
                  <span class="sub-text">综合满意度</span>
                  <el-rate
                    :model-value="evaluationData.overallScore"
                    disabled
                    show-score
                    text-color="#ff9900"
                  />
                </div>
                <div class="eval-rate-item">
                  <span class="sub-text">准时到达</span>
                  <el-rate
                    :model-value="evaluationData.punctualityScore"
                    disabled
                    show-score
                    text-color="#ff9900"
                  />
                </div>
                <div class="eval-rate-item">
                  <span class="sub-text">服务态度</span>
                  <el-rate
                    :model-value="evaluationData.attitudeScore"
                    disabled
                    show-score
                    text-color="#ff9900"
                  />
                </div>
              </div>
              <div class="eval-comment-text">
                评价内容：{{ evaluationData.commentText || '用户未填写文字评价' }}
              </div>
            </div>
          </div>
        </template>
      </div>
    </el-drawer>

    <!-- 审核弹窗 -->
    <el-dialog v-model="reviewDialogVisible" title="社区服务订单审核" width="460px" destroy-on-close>
      <el-form v-if="reviewTarget" label-width="88px">
        <el-form-item label="订单编号">
          <span>{{ reviewTarget.orderNo }}</span>
        </el-form-item>
        <el-form-item label="预约详情">
          <span>
            {{ reviewTarget.elderName }} · {{ reviewTarget.serviceItemName }}（{{ reviewTarget.appointmentDate }}）
          </span>
        </el-form-item>
        <el-form-item label="审核结果">
          <el-radio-group v-model="reviewForm.reviewPass">
            <el-radio :value="true">审核通过（进入待派单）</el-radio>
            <el-radio :value="false">驳回订单</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="reviewForm.reviewPass ? '审核意见' : '驳回原因'">
          <el-input
            v-model="reviewForm.reviewRemark"
            type="textarea"
            :rows="3"
            maxlength="255"
            show-word-limit
            :placeholder="reviewForm.reviewPass ? '选填：可补充派单注意事项' : '必填：请说明驳回原因'"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="reviewDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="reviewSubmitting" @click="handleReviewSubmit">
          提交审核
        </el-button>
      </template>
    </el-dialog>

    <!-- 智能推荐派单抽屉 -->
    <el-drawer v-model="dispatchDrawerVisible" title="智能辅助推荐派单（100分制）" size="540px">
      <div v-loading="recommendLoading" class="drawer-body">
        <div v-if="dispatchTarget" class="order-summary-box">
          <div class="summary-title">{{ dispatchTarget.serviceItemName }}</div>
          <div class="sub-text">
            {{ dispatchTarget.orderNo }} · {{ dispatchTarget.elderName }} ·
            {{ dispatchTarget.appointmentDate }}
            {{ ShiftSlotLabelMap[dispatchTarget.appointmentSlot] ?? dispatchTarget.appointmentSlot }}
          </div>
          <div class="sub-text">社区：{{ dispatchTarget.communityName }}</div>
        </div>

        <h4 class="section-subtitle">系统推荐候选 Top 3</h4>
        <div v-if="recommendList.length === 0" class="empty-sub">
          当前预约时段暂无同时满足资质与空闲排班的推荐人员，可在下方手动指定
        </div>

        <div v-else class="recommend-cards">
          <div
            v-for="(cand, idx) in recommendList"
            :key="cand.staffId"
            class="recommend-card"
          >
            <div class="cand-head">
              <div class="cand-info">
                <span class="top-badge" :class="idx === 0 ? 'is-gold' : 'is-primary'">
                  TOP {{ idx + 1 }}
                </span>
                <span class="cand-name">{{ cand.staffName }}</span>
                <span class="sub-text">{{ cand.jobTitle }}</span>
              </div>
              <div class="cand-score num-tabular">{{ Number(cand.recommendScore).toFixed(2) }} 分</div>
            </div>

            <div class="cand-meta">
              <span>综合评分：{{ Number(cand.avgRating).toFixed(2) }}</span>
              <span>本时段余量：{{ cand.remainingQuota }} 单</span>
              <span>当日已接：{{ cand.todayOrderCount }} 单</span>
            </div>

            <div class="cand-reason-bars">
              <div
                v-for="(bar, bIdx) in cand.matchReasons.map(parseReasonBar)"
                :key="bIdx"
                class="reason-bar-row"
              >
                <span class="reason-bar-label" :title="bar.label">{{ bar.label }}</span>
                <div class="reason-bar-track">
                  <div class="reason-bar-fill" :style="{ width: `${bar.percent}%` }" />
                </div>
                <span v-if="bar.scoreText" class="reason-bar-score num-tabular">{{ bar.scoreText }}</span>
              </div>
            </div>

            <div class="cand-actions">
              <el-button
                type="primary"
                size="small"
                :loading="dispatchSubmitting"
                @click="confirmDispatch(cand.staffId, cand.scheduleId)"
              >
                派给此人
              </el-button>
            </div>
          </div>
        </div>

        <div class="manual-dispatch-box">
          <h4 class="section-subtitle">手动指定人员（兜底）</h4>
          <div class="manual-row">
            <el-select
              v-model="manualStaffId"
              filterable
              placeholder="选择同社区在岗人员（若缺技能将提示警告）"
              style="flex: 1"
            >
              <el-option
                v-for="st in manualStaffOptions"
                :key="st.id"
                :label="`${st.staffName} (${st.jobTitle} · 评分${Number(st.avgRating).toFixed(2)})`"
                :value="st.id"
              />
            </el-select>
            <el-button
              type="warning"
              plain
              :disabled="!manualStaffId"
              :loading="dispatchSubmitting"
              @click="manualStaffId && confirmDispatch(manualStaffId)"
            >
              确认指定
            </el-button>
          </div>
        </div>
      </div>
    </el-drawer>

    <!-- 拒单弹窗 -->
    <el-dialog v-model="rejectDialogVisible" title="派单拒单说明" width="440px" destroy-on-close>
      <el-input
        v-model="rejectReason"
        type="textarea"
        :rows="3"
        maxlength="255"
        show-word-limit
        placeholder="请输入拒单原因（提交后订单将回到待派单队列并释放排班）"
      />
      <template #footer>
        <el-button @click="rejectDialogVisible = false">取消</el-button>
        <el-button type="danger" :loading="rejectSubmitting" @click="handleRejectSubmit">
          确认拒单
        </el-button>
      </template>
    </el-dialog>
  </PageContainer>
</template>

<style scoped>
.bold-text {
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.sub-text {
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.amount-text {
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.appt-cell {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.action-links {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

:deep(.order-detail-drawer .el-drawer__header) {
  margin-bottom: 10px;
}

.clean-descriptions :deep(.el-descriptions__label) {
  color: var(--yilin-text-muted);
  font-weight: 500;
}

.clean-descriptions :deep(.el-descriptions__content) {
  color: var(--yilin-text-primary);
}

.top-badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.03em;
}

.top-badge.is-gold {
  background-color: #fef3c7;
  color: #b45309;
  border: 1px solid #fcd34d;
}

.top-badge.is-primary {
  background-color: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  border: 1px solid var(--el-color-primary-light-7);
}

.cand-reason-bars {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.reason-bar-row {
  display: grid;
  grid-template-columns: minmax(0, 1.3fr) 1fr auto;
  align-items: center;
  gap: 8px;
  font-size: var(--yilin-font-xs);
}

.reason-bar-label {
  color: var(--yilin-text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.reason-bar-track {
  height: 6px;
  border-radius: 999px;
  background-color: #f1f5f9;
  overflow: hidden;
}

.reason-bar-fill {
  height: 100%;
  border-radius: 999px;
  background-color: var(--el-color-primary);
}

.reason-bar-score {
  font-weight: 600;
  color: var(--el-color-primary);
}

.danger-text {
  color: #dc2626;
}

.drawer-body {
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-4);
}

.section-subtitle {
  margin: 0 0 var(--yilin-space-2);
  font-size: var(--yilin-font-base);
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.empty-sub {
  padding: var(--yilin-space-4);
  border-radius: var(--yilin-radius-sm);
  background: #f8fafc;
  color: var(--yilin-text-muted);
  font-size: var(--yilin-font-sm);
  text-align: center;
}

.dispatch-timeline,
.recommend-cards {
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-3);
}

.disp-record-card,
.recommend-card {
  padding: var(--yilin-space-3) var(--yilin-space-4);
  border-radius: var(--yilin-radius-md);
  border: 1px solid #e2e8f0;
  background: var(--yilin-surface);
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-2);
}

.disp-record-top,
.cand-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--yilin-space-2);
}

.disp-badges,
.cand-info {
  display: flex;
  align-items: center;
  gap: var(--yilin-space-2);
}

.cand-name {
  font-size: var(--yilin-font-lg);
  font-weight: 700;
  color: var(--yilin-text-primary);
}

.cand-score {
  font-size: var(--yilin-font-xl);
  font-weight: 800;
  color: var(--el-color-primary);
}

.cand-meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--yilin-space-3);
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-secondary);
}

.cand-reasons {
  display: flex;
  flex-wrap: wrap;
  gap: var(--yilin-space-2);
}

.reason-pill {
  padding: var(--yilin-space-1) var(--yilin-space-2);
  border-radius: var(--yilin-radius-sm);
  background: #ecfdf5;
  border: 1px solid #a7f3d0;
  color: #065f46;
  font-size: var(--yilin-font-xs);
}

.cand-actions {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--yilin-space-1);
}

.order-summary-box {
  padding: var(--yilin-space-3) var(--yilin-space-4);
  border-radius: var(--yilin-radius-md);
  background: var(--el-color-primary-light-9);
  border: 1px solid var(--el-color-primary-light-7);
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-1);
}

.summary-title {
  font-size: var(--yilin-font-lg);
  font-weight: 700;
  color: var(--el-color-primary);
}

.manual-dispatch-box {
  margin-top: var(--yilin-space-2);
  padding-top: var(--yilin-space-3);
  border-top: 1px dashed #e2e8f0;
}

.manual-row {
  display: flex;
  align-items: center;
  gap: var(--yilin-space-3);
}

.eval-rates-grid {
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-1);
  margin: var(--yilin-space-1) 0;
}

.eval-rate-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.eval-comment-text {
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-primary);
  line-height: 1.5;
  padding-top: var(--yilin-space-2);
  border-top: 1px dashed #e2e8f0;
}
</style>
