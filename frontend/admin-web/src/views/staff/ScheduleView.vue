<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus';
import { ArrowLeft, ArrowRight, Calendar, Plus, Refresh } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import {
  resolveSafeRedirect,
  RoleCode,
  ScheduleStatusLabelMap,
  ShiftSlotLabelMap,
  type CommunityInfo,
  type ScheduleStatus,
  type ShiftSlot,
  type StaffScheduleVO,
  type StaffVO,
} from '@shared/index';
import {
  batchCreateSchedulesApi,
  createScheduleApi,
  deleteScheduleApi,
  pageSchedulesApi,
  updateScheduleApi,
} from '@/api/schedule';
import { pageStaffApi } from '@/api/staff';
import { listCommunitiesApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';

const route = useRoute();
const router = useRouter();
const authStore = useAuthStore();
const isAreaAdmin = computed(() => authStore.roles.includes(RoleCode.AREA_ADMIN));
const canWrite = computed(() => authStore.hasPermission('staff:schedule:write'));
const returnToPath = ref<string | null>(null);

const SHIFT_SLOTS: { code: ShiftSlot; title: string; timeRange: string }[] = [
  { code: 'MORNING', title: '上午班', timeRange: '08:00 - 12:00' },
  { code: 'AFTERNOON', title: '下午班', timeRange: '13:30 - 17:30' },
  { code: 'EVENING', title: '晚间班', timeRange: '18:00 - 21:00' },
];

const WEEKDAY_NAMES = ['周一', '周二', '周三', '周四', '周五', '周六', '周日'];

function formatDate(d: Date): string {
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

function getMonday(baseDate: Date): Date {
  const copy = new Date(baseDate.getFullYear(), baseDate.getMonth(), baseDate.getDate());
  const day = copy.getDay();
  const diff = day === 0 ? -6 : 1 - day;
  copy.setDate(copy.getDate() + diff);
  return copy;
}

function disabledPastDate(date: Date): boolean {
  return formatDate(date) < todayStr;
}

function clampToToday(dateStr: string): string {
  return dateStr < todayStr ? todayStr : dateStr;
}

const todayStr = formatDate(new Date());
const currentMonday = ref<Date>(getMonday(new Date()));

const weekDays = computed(() => {
  return Array.from({ length: 7 }, (_, index) => {
    const d = new Date(currentMonday.value);
    d.setDate(d.getDate() + index);
    const fullDate = formatDate(d);
    return {
      date: fullDate,
      shortDate: fullDate.slice(5),
      weekday: WEEKDAY_NAMES[index],
      isToday: fullDate === todayStr,
      isPast: fullDate < todayStr,
    };
  });
});

const weekRangeText = computed(() => {
  const days = weekDays.value;
  return `${days[0].date} ~ ${days[6].date}`;
});

const loading = ref(false);
const submitting = ref(false);
const batchSubmitting = ref(false);
const scheduleList = ref<StaffScheduleVO[]>([]);
const staffOptions = ref<StaffVO[]>([]);
const activeStaffOptions = ref<StaffVO[]>([]);
const communityList = ref<CommunityInfo[]>([]);

const query = reactive({
  staffId: undefined as number | undefined,
  scheduleStatus: '' as string,
  communityId: undefined as number | undefined,
});

// 单元格快速映射：`${workDate}|${shiftSlot}` -> StaffScheduleVO[]
const scheduleCellMap = computed(() => {
  const map = new Map<string, StaffScheduleVO[]>();
  for (const item of scheduleList.value) {
    const key = `${item.workDate}|${item.shiftSlot}`;
    const bucket = map.get(key) ?? [];
    bucket.push(item);
    map.set(key, bucket);
  }
  return map;
});

function getCellItems(workDate: string, shiftSlot: ShiftSlot): StaffScheduleVO[] {
  return scheduleCellMap.value.get(`${workDate}|${shiftSlot}`) ?? [];
}

function statusCardClass(status: ScheduleStatus): string {
  if (status === 'AVAILABLE') return 'pill-available';
  if (status === 'FULL') return 'pill-full';
  return 'pill-off';
}

// 单条新增弹窗
const createDialogVisible = ref(false);
const createFormRef = ref<FormInstance>();
const createForm = reactive({
  staffId: undefined as number | undefined,
  workDate: todayStr,
  shiftSlot: 'MORNING' as ShiftSlot,
  maxOrders: 2,
});

const createRules: FormRules = {
  staffId: [{ required: true, message: '请选择服务人员', trigger: 'change' }],
  workDate: [{ required: true, message: '请选择排班日期', trigger: 'change' }],
  shiftSlot: [{ required: true, message: '请选择班次时段', trigger: 'change' }],
  maxOrders: [{ required: true, message: '请输入最大接单数', trigger: 'blur' }],
};

// 编辑/删除弹窗
const editDialogVisible = ref(false);
const editingSchedule = ref<StaffScheduleVO | null>(null);
const editForm = reactive({
  maxOrders: 2,
  scheduleStatus: 'AVAILABLE' as ScheduleStatus,
});

// 批量生成弹窗
const batchDialogVisible = ref(false);
const batchFormRef = ref<FormInstance>();
const batchForm = reactive({
  staffIds: [] as number[],
  dateRange: [weekDays.value[0].date, weekDays.value[6].date] as [string, string],
  shiftSlots: ['MORNING', 'AFTERNOON'] as ShiftSlot[],
  maxOrders: 2,
});

const batchRules: FormRules = {
  staffIds: [{ type: 'array', required: true, min: 1, message: '请至少选择一名服务人员', trigger: 'change' }],
  dateRange: [{ type: 'array', required: true, len: 2, message: '请选择起止日期', trigger: 'change' }],
  shiftSlots: [{ type: 'array', required: true, min: 1, message: '请至少选择一个班次', trigger: 'change' }],
};

async function loadActiveStaffOptions() {
  try {
    const res = await pageStaffApi({
      pageNum: 1,
      pageSize: 100,
      serviceStatus: 'ACTIVE',
      communityId: isAreaAdmin.value ? query.communityId : undefined,
    });
    activeStaffOptions.value = res.data.records;
  } catch {
    // 统一由拦截器提示
  }
}

async function loadFilterOptions() {
  try {
    const [staffRes, activeRes, commRes] = await Promise.all([
      pageStaffApi({ pageNum: 1, pageSize: 100 }),
      pageStaffApi({
        pageNum: 1,
        pageSize: 100,
        serviceStatus: 'ACTIVE',
        communityId: isAreaAdmin.value ? query.communityId : undefined,
      }),
      listCommunitiesApi(),
    ]);
    staffOptions.value = staffRes.data.records;
    activeStaffOptions.value = activeRes.data.records;
    communityList.value = commRes.data;
  } catch {
    // 统一由拦截器提示
  }
}

async function fetchSchedules() {
  loading.value = true;
  try {
    const days = weekDays.value;
    const res = await pageSchedulesApi({
      pageNum: 1,
      pageSize: 300,
      staffId: query.staffId,
      workDateFrom: days[0].date,
      workDateTo: days[6].date,
      scheduleStatus: query.scheduleStatus || undefined,
      communityId: isAreaAdmin.value ? query.communityId : undefined,
    });
    scheduleList.value = res.data.records;
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
  }
}

function shiftWeek(offsetWeeks: number) {
  const next = new Date(currentMonday.value);
  next.setDate(next.getDate() + offsetWeeks * 7);
  currentMonday.value = next;
  fetchSchedules();
}

function goThisWeek() {
  currentMonday.value = getMonday(new Date());
  fetchSchedules();
}

function handleCommunityChange() {
  loadActiveStaffOptions();
  fetchSchedules();
}

function handleReset() {
  query.staffId = undefined;
  query.scheduleStatus = '';
  query.communityId = undefined;
  loadActiveStaffOptions();
  fetchSchedules();
}

function openCreateDialog(presetDate?: string, presetSlot?: ShiftSlot) {
  const selectedActive =
    query.staffId && activeStaffOptions.value.some((s) => s.id === query.staffId)
      ? query.staffId
      : activeStaffOptions.value[0]?.id;
  createForm.staffId = selectedActive;
  createForm.workDate = clampToToday(presetDate || weekDays.value[0].date);
  createForm.shiftSlot = presetSlot || 'MORNING';
  createForm.maxOrders = 2;
  createDialogVisible.value = true;
}

async function handleCreateSubmit() {
  const valid = await createFormRef.value?.validate().catch(() => false);
  if (!valid || !createForm.staffId) return;

  submitting.value = true;
  try {
    await createScheduleApi({
      staffId: createForm.staffId,
      workDate: createForm.workDate,
      shiftSlot: createForm.shiftSlot,
      maxOrders: createForm.maxOrders,
    });
    ElMessage.success('新增排班成功');
    createDialogVisible.value = false;
    await fetchSchedules();
  } catch {
    // 统一由拦截器提示
  } finally {
    submitting.value = false;
  }
}

function openEditDialog(item: StaffScheduleVO) {
  editingSchedule.value = item;
  editForm.maxOrders = item.maxOrders;
  editForm.scheduleStatus = item.scheduleStatus;
  editDialogVisible.value = true;
}

async function handleEditSubmit() {
  if (!editingSchedule.value) return;
  submitting.value = true;
  try {
    await updateScheduleApi(editingSchedule.value.id, {
      maxOrders: editForm.maxOrders,
      scheduleStatus: editForm.scheduleStatus,
    });
    ElMessage.success('排班配置已更新');
    editDialogVisible.value = false;
    await fetchSchedules();
  } catch {
    // 统一由拦截器提示
  } finally {
    submitting.value = false;
  }
}

async function handleDeleteSchedule() {
  if (!editingSchedule.value) return;
  const target = editingSchedule.value;
  try {
    await ElMessageBox.confirm(
      `确定删除「${target.staffName}」在 ${target.workDate} ${ShiftSlotLabelMap[target.shiftSlot] || target.shiftSlot} 的排班吗？`,
      '删除确认',
      {
        confirmButtonText: '确定删除',
        cancelButtonText: '取消',
        type: 'warning',
      },
    );
    await deleteScheduleApi(target.id);
    ElMessage.success('排班已删除');
    editDialogVisible.value = false;
    await fetchSchedules();
  } catch {
    // 用户取消或已占单返回 409 时由全局拦截器提示
  }
}

function openBatchDialog() {
  const defaultStaffIds =
    query.staffId && activeStaffOptions.value.some((s) => s.id === query.staffId)
      ? [query.staffId]
      : activeStaffOptions.value.slice(0, 2).map((s) => s.id);
  const start = clampToToday(weekDays.value[0].date);
  const rawEnd = weekDays.value[6].date;
  const end = rawEnd < start ? start : rawEnd;
  batchForm.staffIds = defaultStaffIds;
  batchForm.dateRange = [start, end];
  batchForm.shiftSlots = ['MORNING', 'AFTERNOON'];
  batchForm.maxOrders = 2;
  batchDialogVisible.value = true;
}

async function handleBatchSubmit() {
  const valid = await batchFormRef.value?.validate().catch(() => false);
  if (!valid) return;

  const [dateFrom, dateTo] = batchForm.dateRange;
  const start = new Date(dateFrom);
  const end = new Date(dateTo);
  const spanDays = Math.floor((end.getTime() - start.getTime()) / 86400000) + 1;
  if (spanDays > 31) {
    ElMessage.warning('排班日期范围不得超过 31 天');
    return;
  }

  batchSubmitting.value = true;
  try {
    const res = await batchCreateSchedulesApi({
      staffIds: batchForm.staffIds,
      dateFrom,
      dateTo,
      shiftSlots: batchForm.shiftSlots,
      maxOrders: batchForm.maxOrders,
    });
    ElMessage.success(
      `批量排班完成：新增 ${res.data.createdCount} 条，跳过已存在 ${res.data.skippedCount} 条`,
    );
    batchDialogVisible.value = false;
    await fetchSchedules();
    if (returnToPath.value) {
      const targetPath = returnToPath.value;
      returnToPath.value = null;
      await router.push(targetPath);
    }
  } catch {
    // 统一由拦截器提示
  } finally {
    batchSubmitting.value = false;
  }
}

function applyRoutePreFill() {
  const rawReturnTo = typeof route.query.returnTo === 'string' ? route.query.returnTo : '';
  returnToPath.value = rawReturnTo ? resolveSafeRedirect(rawReturnTo, '') || null : null;

  const qCommId = Number(route.query.communityId);
  if (isAreaAdmin.value && Number.isInteger(qCommId) && qCommId > 0) {
    query.communityId = qCommId;
  }

  const rawDateFrom = typeof route.query.dateFrom === 'string' ? route.query.dateFrom.trim() : '';
  const rawDateTo = typeof route.query.dateTo === 'string' ? route.query.dateTo.trim() : '';
  const isYmd = (s: string) => /^\d{4}-\d{2}-\d{2}$/.test(s);
  if (isYmd(rawDateFrom)) {
    const [y, m, d] = rawDateFrom.split('-').map(Number);
    currentMonday.value = getMonday(new Date(y, m - 1, d));
  }

  if (route.query.openBatch === '1' && canWrite.value) {
    const start = isYmd(rawDateFrom) ? clampToToday(rawDateFrom) : clampToToday(weekDays.value[0].date);
    const endCandidate = isYmd(rawDateTo) ? clampToToday(rawDateTo) : start;
    const end = endCandidate < start ? start : endCandidate;

    const rawSlot = typeof route.query.shiftSlot === 'string' ? route.query.shiftSlot.trim() : '';
    const validSlot = SHIFT_SLOTS.some((s) => s.code === rawSlot)
      ? ([rawSlot] as ShiftSlot[])
      : (['MORNING', 'AFTERNOON'] as ShiftSlot[]);

    const rawStaffIds = typeof route.query.staffIds === 'string' ? route.query.staffIds : '';
    const parsedStaffIds = rawStaffIds
      .split(',')
      .map((s) => Number(s.trim()))
      .filter((id) => Number.isInteger(id) && activeStaffOptions.value.some((st) => st.id === id));

    const fallbackStaffIds =
      parsedStaffIds.length > 0
        ? parsedStaffIds
        : activeStaffOptions.value
            .filter((s) => !query.communityId || s.communityId === query.communityId)
            .map((s) => s.id);

    batchForm.staffIds = fallbackStaffIds;
    batchForm.dateRange = [start, end];
    batchForm.shiftSlots = validSlot;
    batchForm.maxOrders = 2;
    batchDialogVisible.value = true;
  }
}

onMounted(async () => {
  await loadFilterOptions();
  applyRoutePreFill();
  await fetchSchedules();
});
</script>

<template>
  <PageContainer title="排班管理" description="按周编排服务人员早、中、晚班次接单容量与在岗排班状态">
    <section class="schedule-toolbar yilin-card" aria-label="排班工具栏">
      <div class="toolbar-seg week-nav">
        <el-button :icon="ArrowLeft" @click="shiftWeek(-1)">上一周</el-button>
        <el-button :icon="Calendar" @click="goThisWeek">本周 · {{ weekRangeText }}</el-button>
        <el-button @click="shiftWeek(1)">
          下一周
          <el-icon class="el-icon--right"><ArrowRight /></el-icon>
        </el-button>
      </div>

      <span class="toolbar-divider" aria-hidden="true" />

      <div class="toolbar-seg filter-seg">
        <el-select
          v-model="query.staffId"
          placeholder="筛选服务人员"
          clearable
          filterable
          style="width: 165px"
          @change="fetchSchedules"
        >
          <el-option
            v-for="st in staffOptions"
            :key="st.id"
            :label="`${st.staffName} (${st.staffCode})`"
            :value="st.id"
          />
        </el-select>

        <el-select
          v-model="query.scheduleStatus"
          placeholder="排班状态"
          clearable
          style="width: 115px"
          @change="fetchSchedules"
        >
          <el-option
            v-for="(label, code) in ScheduleStatusLabelMap"
            :key="code"
            :label="label"
            :value="code"
          />
        </el-select>

        <el-select
          v-if="isAreaAdmin"
          v-model="query.communityId"
          placeholder="所属社区"
          clearable
          style="width: 150px"
          @change="handleCommunityChange"
        >
          <el-option
            v-for="item in communityList"
            :key="item.id"
            :label="item.communityName"
            :value="item.id"
          />
        </el-select>

        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>

      <span v-permission="'staff:schedule:write'" class="toolbar-divider" aria-hidden="true" />

      <div v-permission="'staff:schedule:write'" class="toolbar-seg action-row">
        <el-button :icon="Plus" @click="openCreateDialog()">新增单条排班</el-button>
        <el-button type="primary" :icon="Calendar" @click="openBatchDialog">批量生成排班</el-button>
      </div>
    </section>

    <div class="yilin-card matrix-card" v-loading="loading">
      <div class="matrix-legend">
        <span>本周共展示 <strong>{{ scheduleList.length }}</strong> 条排班（点击排班卡片可维护容量/状态或删除，点击格子右上角 + 可快速新增）</span>
        <div class="legend-tags">
          <span class="legend-dot available">可预约</span>
          <span class="legend-dot full">已约满</span>
          <span class="legend-dot off">停班</span>
        </div>
      </div>

      <div class="week-table-scroll">
        <table class="week-matrix">
          <thead>
            <tr>
              <th class="slot-col">班次 / 日期</th>
              <th
                v-for="day in weekDays"
                :key="day.date"
                :class="{ 'is-today': day.isToday }"
              >
                <div class="day-head">
                  <span class="day-week">{{ day.weekday }}</span>
                  <span class="day-date">{{ day.shortDate }}</span>
                </div>
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="slot in SHIFT_SLOTS" :key="slot.code">
              <td class="slot-label-cell">
                <div class="slot-title">{{ slot.title }}</div>
                <div class="slot-time">{{ slot.timeRange }}</div>
              </td>
              <td
                v-for="day in weekDays"
                :key="`${slot.code}-${day.date}`"
                class="schedule-cell"
                :class="{ 'is-today-col': day.isToday }"
              >
                <div class="cell-header">
                  <button
                    v-if="canWrite && !day.isPast"
                    type="button"
                    class="cell-add-btn"
                    :title="`在 ${day.date} ${slot.title} 新增排班`"
                    @click="openCreateDialog(day.date, slot.code)"
                  >
                    +
                  </button>
                </div>

                <div class="cell-items">
                  <button
                    v-for="item in getCellItems(day.date, slot.code)"
                    :key="item.id"
                    type="button"
                    class="schedule-pill"
                    :class="statusCardClass(item.scheduleStatus)"
                    @click="openEditDialog(item)"
                  >
                    <div class="pill-top">
                      <span class="pill-name">{{ item.staffName }}</span>
                      <span class="pill-quota">{{ item.bookedOrders }}/{{ item.maxOrders }}</span>
                    </div>
                    <div class="pill-sub">
                      <span>{{ ScheduleStatusLabelMap[item.scheduleStatus] || item.scheduleStatus }}</span>
                      <span v-if="isAreaAdmin" class="pill-comm">{{ item.communityName.replace('颐邻·', '') }}</span>
                    </div>
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- 单条新增排班弹窗 -->
    <el-dialog v-model="createDialogVisible" title="新增单条排班" width="460px" destroy-on-close>
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-width="96px">
        <el-form-item label="服务人员" prop="staffId">
          <el-select v-model="createForm.staffId" filterable placeholder="请选择在岗服务人员" style="width: 100%">
            <el-option
              v-for="st in activeStaffOptions"
              :key="st.id"
              :label="`${st.staffName} (${st.staffCode} · ${st.communityName})`"
              :value="st.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="排班日期" prop="workDate">
          <el-date-picker
            v-model="createForm.workDate"
            type="date"
            value-format="YYYY-MM-DD"
            :disabled-date="disabledPastDate"
            placeholder="请选择排班日期"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="班次时段" prop="shiftSlot">
          <el-select v-model="createForm.shiftSlot" style="width: 100%">
            <el-option
              v-for="slot in SHIFT_SLOTS"
              :key="slot.code"
              :label="`${slot.title} (${slot.timeRange})`"
              :value="slot.code"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="最大接单数" prop="maxOrders">
          <el-input-number v-model="createForm.maxOrders" :min="1" :max="20" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleCreateSubmit">确定新增</el-button>
      </template>
    </el-dialog>

    <!-- 排班详情与维护弹窗 -->
    <el-dialog v-model="editDialogVisible" title="排班详情与维护" width="460px" destroy-on-close>
      <el-form v-if="editingSchedule" label-width="96px">
        <el-form-item label="服务人员">
          <span>{{ editingSchedule.staffName }}（{{ editingSchedule.staffCode }}）</span>
        </el-form-item>
        <el-form-item label="日期班次">
          <span>
            {{ editingSchedule.workDate }} ·
            {{ ShiftSlotLabelMap[editingSchedule.shiftSlot] || editingSchedule.shiftSlot }}
          </span>
        </el-form-item>
        <el-form-item label="当前已占单">
          <el-tag type="info" size="small">
            {{ editingSchedule.bookedOrders }} 单（仅由派单流程自动变更）
          </el-tag>
        </el-form-item>
        <el-form-item label="最大接单数">
          <el-input-number
            v-model="editForm.maxOrders"
            :min="Math.max(1, editingSchedule.bookedOrders)"
            :max="20"
            :disabled="!canWrite"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="排班状态">
          <el-select v-model="editForm.scheduleStatus" :disabled="!canWrite" style="width: 100%">
            <el-option
              v-for="(label, code) in ScheduleStatusLabelMap"
              :key="code"
              :label="label"
              :value="code"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="edit-footer">
          <el-button
            v-permission="'staff:schedule:write'"
            type="danger"
            plain
            @click="handleDeleteSchedule"
          >
            删除排班
          </el-button>
          <div>
            <el-button @click="editDialogVisible = false">关闭</el-button>
            <el-button
              v-permission="'staff:schedule:write'"
              type="primary"
              :loading="submitting"
              @click="handleEditSubmit"
            >
              保存修改
            </el-button>
          </div>
        </div>
      </template>
    </el-dialog>

    <!-- 批量生成排班弹窗 -->
    <el-dialog v-model="batchDialogVisible" title="批量生成排班" width="540px" destroy-on-close>
      <el-form ref="batchFormRef" :model="batchForm" :rules="batchRules" label-width="100px">
        <el-form-item label="服务人员" prop="staffIds">
          <el-select
            v-model="batchForm.staffIds"
            multiple
            filterable
            placeholder="请选择需要排班的在岗服务人员"
            style="width: 100%"
          >
            <el-option
              v-for="st in activeStaffOptions"
              :key="st.id"
              :label="`${st.staffName} (${st.communityName})`"
              :value="st.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="排班日期" prop="dateRange">
          <el-date-picker
            v-model="batchForm.dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            :disabled-date="disabledPastDate"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            style="width: 100%"
          />
          <div class="form-hint">单次跨度不得超过 31 天；已存在排班组合将自动跳过并统计</div>
        </el-form-item>
        <el-form-item label="班次时段" prop="shiftSlots">
          <el-checkbox-group v-model="batchForm.shiftSlots">
            <el-checkbox
              v-for="slot in SHIFT_SLOTS"
              :key="slot.code"
              :value="slot.code"
            >
              {{ slot.title }}
            </el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item label="最大接单数">
          <el-input-number v-model="batchForm.maxOrders" :min="1" :max="20" style="width: 180px" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="batchDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="batchSubmitting" @click="handleBatchSubmit">
          开始批量生成
        </el-button>
      </template>
    </el-dialog>
  </PageContainer>
</template>

<style scoped>
.schedule-toolbar {
  padding: var(--yilin-space-3) var(--yilin-space-4);
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--yilin-space-3);
}

.toolbar-seg {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--yilin-space-2);
}

.filter-seg {
  flex: 1 1 auto;
}

.toolbar-divider {
  width: 1px;
  height: 22px;
  background-color: var(--yilin-border);
  flex-shrink: 0;
}

.action-row,
.week-nav {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--yilin-space-2);
}

.matrix-card {
  padding: var(--yilin-space-4) var(--yilin-space-5);
}

.matrix-legend {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--yilin-space-3);
  margin-bottom: var(--yilin-space-4);
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
}

.legend-tags {
  display: flex;
  align-items: center;
  gap: var(--yilin-space-4);
}

.legend-dot {
  display: inline-flex;
  align-items: center;
  gap: var(--yilin-space-1);
  font-size: var(--yilin-font-xs);
}

.legend-dot::before {
  content: '';
  width: 10px;
  height: 10px;
  border-radius: 3px;
}

.legend-dot.available::before {
  background: #10b981;
}

.legend-dot.full::before {
  background: #f59e0b;
}

.legend-dot.off::before {
  background: #94a3b8;
}

.week-table-scroll {
  overflow-x: auto;
}

.week-matrix {
  width: 100%;
  min-width: 980px;
  border-collapse: collapse;
  table-layout: fixed;
}

.week-matrix th,
.week-matrix td {
  border: 1px solid #e2e8f0;
  vertical-align: top;
}

.week-matrix th {
  background: #f8fafc;
  padding: var(--yilin-space-3) var(--yilin-space-2);
  text-align: center;
}

.week-matrix th.is-today {
  background: #ecfdf5;
  color: #047857;
}

.slot-col {
  width: 120px;
}

.day-head {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.day-week {
  font-size: var(--yilin-font-sm);
  font-weight: 600;
}

.day-date {
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.slot-label-cell {
  background: #f8fafc;
  padding: var(--yilin-space-4) var(--yilin-space-3);
  text-align: center;
}

.slot-title {
  font-size: var(--yilin-font-sm);
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.slot-time {
  margin-top: var(--yilin-space-1);
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.schedule-cell {
  padding: var(--yilin-space-2);
  min-height: 122px;
  background: var(--yilin-surface);
}

.schedule-cell.is-today-col {
  background: #f8fffc;
}

.cell-header {
  display: flex;
  justify-content: flex-end;
  min-height: 20px;
  margin-bottom: var(--yilin-space-1);
}

.cell-add-btn {
  width: 20px;
  height: 20px;
  border: 1px dashed #cbd5e1;
  border-radius: var(--yilin-radius-sm);
  background: #f8fafc;
  color: #475569;
  font-size: var(--yilin-font-base);
  line-height: 1;
  cursor: pointer;
  opacity: 0;
  pointer-events: none;
  transition: opacity 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}

.schedule-cell:hover .cell-add-btn,
.schedule-cell:focus-within .cell-add-btn {
  opacity: 1;
  pointer-events: auto;
}

.cell-add-btn:hover {
  border-color: var(--el-color-primary);
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
}

.cell-items {
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-2);
}

.schedule-pill {
  width: 100%;
  text-align: left;
  padding: var(--yilin-space-2);
  border-radius: var(--yilin-radius-sm);
  border: 1px solid transparent;
  cursor: pointer;
  transition: transform 0.12s ease, box-shadow 0.12s ease;
}

.schedule-pill:hover {
  transform: translateY(-1px);
  box-shadow: 0 2px 6px rgba(15, 23, 42, 0.08);
}

.pill-available {
  background: #ecfdf5;
  border-color: #a7f3d0;
  color: #065f46;
}

.pill-full {
  background: #fffbeb;
  border-color: #fde68a;
  color: #92400e;
}

.pill-off {
  background: #f1f5f9;
  border-color: #cbd5e1;
  color: #475569;
}

.pill-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--yilin-space-1);
  font-size: var(--yilin-font-sm);
  font-weight: 600;
}

.pill-quota {
  font-size: var(--yilin-font-xs);
  font-variant-numeric: tabular-nums;
}

.pill-sub {
  margin-top: 2px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: var(--yilin-font-xs);
  opacity: 0.85;
}

.cell-empty {
  padding: var(--yilin-space-4) 0;
  text-align: center;
  font-size: var(--yilin-font-xs);
  color: #cbd5e1;
}

.edit-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
}

.form-hint {
  margin-top: var(--yilin-space-1);
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}
</style>
