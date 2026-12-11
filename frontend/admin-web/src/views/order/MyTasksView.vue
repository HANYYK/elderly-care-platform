<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus';
import { ArrowDown, CircleCheck, Location, Refresh, View } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import DataTableCard from '@/components/DataTableCard.vue';
import StatusDot from '@/components/StatusDot.vue';
import {
  ExecStatusLabelMap,
  formatDateTime,
  OrderStatusLabelMap,
  OrderStatusToneMap,
  ShiftSlotLabelMap,
  type ExecutionRecordVO,
  type OrderDetailVO,
  type OrderVO,
} from '@shared/index';
import {
  acceptDispatchApi,
  checkInOrderApi,
  getOrderDetailApi,
  getOrderExecutionApi,
  pageOrdersApi,
  rejectDispatchApi,
  submitOrderExecutionApi,
} from '@/api/order';

const TASK_TABS = [
  { status: 'DISPATCHED', label: '待接单' },
  { status: 'ACCEPTED', label: '待上门签到' },
  { status: 'IN_SERVICE', label: '服务执行中' },
  { status: 'PENDING_CONFIRM', label: '待用户确认' },
];

const loading = ref(false);
const activeStatus = ref('DISPATCHED');
const taskList = ref<OrderVO[]>([]);

// 拒单弹窗
const rejectVisible = ref(false);
const rejectSubmitting = ref(false);
const rejectTarget = ref<OrderVO | null>(null);
const rejectReason = ref('');

// 完工提交弹窗
const submitVisible = ref(false);
const submitSubmitting = ref(false);
const submitTarget = ref<OrderVO | null>(null);
const submitFormRef = ref<FormInstance>();
const submitForm = reactive({
  serviceSummary: '',
  abnormalNote: '',
});

const submitRules: FormRules = {
  serviceSummary: [
    { required: true, message: '请填写服务总结', trigger: 'blur' },
    { min: 10, max: 1000, message: '服务总结长度须在 10 至 1000 个字符之间', trigger: 'blur' },
  ],
};

// 详情弹窗
const detailVisible = ref(false);
const detailLoading = ref(false);
const detailOrder = ref<OrderDetailVO | null>(null);
const detailExec = ref<ExecutionRecordVO | null>(null);

async function fetchTasks() {
  loading.value = true;
  try {
    const res = await pageOrdersApi({
      pageNum: 1,
      pageSize: 50,
      orderStatus: activeStatus.value,
      assignedToMe: true,
    });
    taskList.value = res.data.records;
  } finally {
    loading.value = false;
  }
}

function statusTone(status: string) {
  return OrderStatusToneMap[status] ?? 'info';
}

function shiftShortLabel(slot: string): string {
  if (slot === 'MORNING') return '上午班';
  if (slot === 'AFTERNOON') return '下午班';
  if (slot === 'EVENING') return '晚间班';
  return ShiftSlotLabelMap[slot] ?? slot;
}

function handleTaskMore(row: OrderVO, cmd: string) {
  if (cmd === 'reject') openReject(row);
}

async function handleAccept(row: OrderVO) {
  try {
    await ElMessageBox.confirm(`确认接收订单「${row.orderNo}」的上门服务任务吗？`, '接单确认', {
      confirmButtonText: '确认接单',
      cancelButtonText: '取消',
      type: 'info',
    });
    await acceptDispatchApi(row.id);
    ElMessage.success('已确认接单，请按预约时段上门签到');
    await fetchTasks();
  } catch {
    // 用户取消
  }
}

function openReject(row: OrderVO) {
  rejectTarget.value = row;
  rejectReason.value = '';
  rejectVisible.value = true;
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
    ElMessage.success('已拒单并退回待派单队列');
    rejectVisible.value = false;
    await fetchTasks();
  } finally {
    rejectSubmitting.value = false;
  }
}

async function handleCheckIn(row: OrderVO) {
  try {
    await ElMessageBox.confirm(
      `确认已抵达「${row.serviceAddress}」并为老人「${row.elderName}」开始服务吗？`,
      '上门签到确认',
      {
        confirmButtonText: '确认签到',
        cancelButtonText: '取消',
        type: 'success',
      },
    );
    await checkInOrderApi(row.id);
    ElMessage.success('上门签到成功，订单已进入服务执行中');
    await fetchTasks();
  } catch {
    // 用户取消
  }
}

function openSubmitModal(row: OrderVO) {
  submitTarget.value = row;
  submitForm.serviceSummary = '';
  submitForm.abnormalNote = '';
  submitVisible.value = true;
}

async function handleSubmitExecution() {
  if (!submitTarget.value) return;
  const valid = await submitFormRef.value?.validate().catch(() => false);
  if (!valid) return;

  submitSubmitting.value = true;
  try {
    const res = await submitOrderExecutionApi(submitTarget.value.id, {
      serviceSummary: submitForm.serviceSummary.trim(),
      abnormalNote: submitForm.abnormalNote.trim() || undefined,
    });
    const mins = res.data.serviceMinutes ?? 0;
    ElMessage.success(`完工记录已提交（本次服务约 ${mins} 分钟），待用户确认`);
    submitVisible.value = false;
    await fetchTasks();
  } finally {
    submitSubmitting.value = false;
  }
}

async function openDetail(row: OrderVO) {
  detailVisible.value = true;
  detailLoading.value = true;
  detailOrder.value = null;
  detailExec.value = null;
  try {
    const [detailRes, execRes] = await Promise.all([
      getOrderDetailApi(row.id),
      getOrderExecutionApi(row.id),
    ]);
    detailOrder.value = detailRes.data;
    detailExec.value = execRes.data;
  } finally {
    detailLoading.value = false;
  }
}

onMounted(fetchTasks);
</script>

<template>
  <PageContainer title="待办服务" description="处理指派给本人的上门服务派单、签到与完工提交">
    <template #actions>
      <el-button :icon="Refresh" @click="fetchTasks">刷新任务</el-button>
    </template>

    <div class="yilin-card header-card">
      <el-tabs v-model="activeStatus" @tab-change="fetchTasks">
        <el-tab-pane
          v-for="tab in TASK_TABS"
          :key="tab.status"
          :label="tab.label"
          :name="tab.status"
        />
      </el-tabs>
    </div>

    <DataTableCard :data="taskList" :loading="loading" :show-pagination="false">
        <el-table-column prop="orderNo" label="订单编号" min-width="155" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono-code">{{ row.orderNo }}</span>
          </template>
        </el-table-column>
        <el-table-column label="老人与联系电话" min-width="145" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="bold-text">{{ row.elderName }}</div>
            <div class="sub-text num-tabular">{{ row.contactPhone }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="serviceItemName" label="服务项目" min-width="150" show-overflow-tooltip />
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
        <el-table-column prop="serviceAddress" label="上门服务地址" min-width="200" show-overflow-tooltip />
        <el-table-column label="当前状态" min-width="115">
          <template #default="{ row }">
            <StatusDot
              :label="OrderStatusLabelMap[row.orderStatus] ?? row.orderStatus"
              :tone="statusTone(row.orderStatus)"
            />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="205" fixed="right">
          <template #default="{ row }">
            <div class="action-links">
              <el-button link type="primary" :icon="View" @click="openDetail(row)">详情</el-button>
              <template v-if="row.orderStatus === 'DISPATCHED'">
                <el-button type="primary" size="small" @click="handleAccept(row)">接单</el-button>
                <el-dropdown
                  trigger="click"
                  @command="(cmd: string) => handleTaskMore(row, cmd)"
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
              </template>
              <el-button
                v-else-if="row.orderStatus === 'ACCEPTED'"
                link
                type="primary"
                :icon="Location"
                @click="handleCheckIn(row)"
              >
                上门签到
              </el-button>
              <el-button
                v-else-if="row.orderStatus === 'IN_SERVICE'"
                link
                type="primary"
                :icon="CircleCheck"
                @click="openSubmitModal(row)"
              >
                完工提交
              </el-button>
            </div>
          </template>
        </el-table-column>
    </DataTableCard>

    <!-- 拒单弹窗 -->
    <el-dialog v-model="rejectVisible" title="拒单说明" width="440px" destroy-on-close>
      <el-input
        v-model="rejectReason"
        type="textarea"
        :rows="3"
        maxlength="255"
        show-word-limit
        placeholder="请输入拒单原因"
      />
      <template #footer>
        <el-button @click="rejectVisible = false">取消</el-button>
        <el-button type="danger" :loading="rejectSubmitting" @click="handleRejectSubmit">确认拒单</el-button>
      </template>
    </el-dialog>

    <!-- 完工提交弹窗 -->
    <el-dialog v-model="submitVisible" title="提交服务完工总结" width="520px" destroy-on-close>
      <el-form ref="submitFormRef" :model="submitForm" :rules="submitRules" label-width="92px">
        <el-form-item v-if="submitTarget" label="订单信息">
          <span>{{ submitTarget.orderNo }} · {{ submitTarget.elderName }}（{{ submitTarget.serviceItemName }}）</span>
        </el-form-item>
        <el-form-item label="服务总结" prop="serviceSummary">
          <el-input
            v-model="submitForm.serviceSummary"
            type="textarea"
            :rows="4"
            maxlength="1000"
            show-word-limit
            placeholder="请如实填写服务过程、照护细节与老人状态（至少10个字）"
          />
        </el-form-item>
        <el-form-item label="异常说明">
          <el-input
            v-model="submitForm.abnormalNote"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
            placeholder="选填：如发现居家安全隐患或突发状况请备注"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="submitVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitSubmitting" @click="handleSubmitExecution">
          确认提交完工
        </el-button>
      </template>
    </el-dialog>

    <!-- 任务与执行详情抽屉 -->
    <el-drawer v-model="detailVisible" title="待办任务详情" size="500px">
      <div v-loading="detailLoading" class="drawer-body">
        <template v-if="detailOrder">
          <el-descriptions :column="1" border>
            <el-descriptions-item label="订单编号">{{ detailOrder.orderNo }}</el-descriptions-item>
            <el-descriptions-item label="服务项目">{{ detailOrder.serviceItemName }}</el-descriptions-item>
            <el-descriptions-item label="老人姓名">{{ detailOrder.elderName }}</el-descriptions-item>
            <el-descriptions-item label="联系电话">{{ detailOrder.contactPhone }}</el-descriptions-item>
            <el-descriptions-item label="上门地址">{{ detailOrder.serviceAddress }}</el-descriptions-item>
            <el-descriptions-item label="特殊说明">{{ detailOrder.remark || '无' }}</el-descriptions-item>
          </el-descriptions>

          <div class="exec-box">
            <h4 class="exec-title">执行进度</h4>
            <div v-if="!detailExec" class="sub-text">暂未签到</div>
            <el-descriptions v-else :column="1" border>
              <el-descriptions-item label="执行状态">
                {{ ExecStatusLabelMap[detailExec.execStatus] || detailExec.execStatus }}
              </el-descriptions-item>
              <el-descriptions-item label="签到时间">
                <span class="num-tabular">{{ formatDateTime(detailExec.checkInTime) }}</span>
              </el-descriptions-item>
              <el-descriptions-item v-if="detailExec.checkOutTime" label="签退时间">
                <span class="num-tabular">{{ formatDateTime(detailExec.checkOutTime) }}</span>（{{
                  detailExec.serviceMinutes ?? 0
                }}
                分钟）
              </el-descriptions-item>
              <el-descriptions-item v-if="detailExec.serviceSummary" label="服务总结">
                {{ detailExec.serviceSummary }}
              </el-descriptions-item>
              <el-descriptions-item v-if="detailExec.abnormalNote" label="异常说明">
                {{ detailExec.abnormalNote }}
              </el-descriptions-item>
            </el-descriptions>
          </div>
        </template>
      </div>
    </el-drawer>
  </PageContainer>
</template>

<style scoped>
.header-card {
  padding: var(--yilin-space-2) var(--yilin-space-5) 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--yilin-space-3);
}

.header-card :deep(.el-tabs__header) {
  margin-bottom: 0;
}

.bold-text {
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.sub-text {
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.drawer-body {
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-4);
}

.exec-title {
  margin: 0 0 var(--yilin-space-2);
  font-size: var(--yilin-font-base);
  font-weight: 600;
}

.appt-cell {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.action-links {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
</style>
