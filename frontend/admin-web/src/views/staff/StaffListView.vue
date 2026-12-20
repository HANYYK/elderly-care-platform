<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { ArrowDown, Plus, Refresh, Search, StarFilled } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import FilterCard from '@/components/FilterCard.vue';
import DataTableCard from '@/components/DataTableCard.vue';
import StatusDot from '@/components/StatusDot.vue';
import {
  CertLevelLabelMap,
  RoleCode,
  StaffServiceStatusLabelMap,
  StaffServiceStatusToneMap,
  type CommunityInfo,
  type ServiceSkillVO,
  type StaffCreateRequest,
  type StaffSkillVO,
  type StaffUpdateRequest,
  type StaffVO,
  type UserVO,
} from '@shared/index';
import {
  createStaffApi,
  getStaffDetailApi,
  listServiceSkillsApi,
  pageStaffApi,
  replaceStaffSkillsApi,
  updateStaffApi,
  updateStaffStatusApi,
} from '@/api/staff';
import { listCommunitiesApi, pageUsersApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';

const authStore = useAuthStore();
const isAreaAdmin = computed(() => authStore.roles.includes(RoleCode.AREA_ADMIN));
const canWrite = computed(() => authStore.hasPermission('staff:profile:write'));

const loading = ref(false);
const submitting = ref(false);
const skillSubmitting = ref(false);
const total = ref(0);
const tableData = ref<StaffVO[]>([]);
const communityList = ref<CommunityInfo[]>([]);
const enabledSkillList = ref<ServiceSkillVO[]>([]);

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  serviceStatus: '',
  skillCode: '',
  communityId: undefined as number | undefined,
});

const dialogVisible = ref(false);
const editingId = ref<number | null>(null);
const editingOriginalUserId = ref<number | null>(null);
const formRef = ref<FormInstance>();
const workerUserLoading = ref(false);
const workerUserOptions = ref<UserVO[]>([]);

const form = reactive({
  userId: null as number | null,
  communityId: undefined as number | undefined,
  staffName: '',
  phone: '',
  gender: 2,
  jobTitle: '社区养老护理员',
  workYears: 1,
  serviceStatus: 'ACTIVE',
});

const dialogTitle = computed(() => (editingId.value ? '编辑服务人员' : '新增服务人员'));

const formRules: FormRules = {
  communityId: [{ required: true, message: '请选择所属社区', trigger: 'change' }],
  staffName: [{ required: true, message: '请输入人员姓名', trigger: 'blur' }],
  phone: [
    { required: true, message: '请输入联系电话', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '请输入正确的11位手机号', trigger: 'blur' },
  ],
  jobTitle: [{ required: true, message: '请输入岗位名称', trigger: 'blur' }],
};

// 技能分配弹窗状态
const skillDialogVisible = ref(false);
const skillTargetStaff = ref<StaffVO | null>(null);
const selectedSkillIds = ref<number[]>([]);
const skillCertLevelMap = ref<Record<number, string>>({});

const CERT_LEVEL_OPTIONS = [
  { value: 'JUNIOR', label: '初级' },
  { value: 'STANDARD', label: '标准' },
  { value: 'SENIOR', label: '高级' },
  { value: 'EXPERT', label: '资深专家' },
];

function statusTone(status: string) {
  return StaffServiceStatusToneMap[status] ?? 'info';
}

function formatSkillTag(skill: StaffSkillVO): string {
  const levelLabel = CertLevelLabelMap[skill.certLevel] || skill.certLevel || '标准';
  return `${skill.skillName}（${levelLabel}）`;
}

function formatAllSkillsTooltip(skills: StaffSkillVO[]): string {
  return skills.map((s) => formatSkillTag(s)).join('、');
}

async function loadOptions() {
  const [commRes, skillRes] = await Promise.all([
    listCommunitiesApi(),
    listServiceSkillsApi({ includeDisabled: false }),
  ]);
  communityList.value = commRes.data;
  enabledSkillList.value = skillRes.data;
}

async function loadBindableWorkerUsers(
  communityId: number | undefined,
  currentBoundUserId: number | null,
) {
  workerUserLoading.value = true;
  try {
    const [usersRes, staffRes] = await Promise.all([
      pageUsersApi({
        pageNum: 1,
        pageSize: 100,
        roleCode: RoleCode.WORKER,
        communityId: isAreaAdmin.value ? communityId : undefined,
      }),
      pageStaffApi({
        pageNum: 1,
        pageSize: 100,
        communityId: isAreaAdmin.value ? communityId : undefined,
      }),
    ]);
    const occupiedUserIds = new Set<number>();
    for (const item of staffRes.data.records) {
      if (item.userId != null && item.userId !== currentBoundUserId) {
        occupiedUserIds.add(item.userId);
      }
    }
    workerUserOptions.value = usersRes.data.records.filter(
      (u) =>
        (communityId == null || u.communityId === communityId) &&
        !occupiedUserIds.has(u.id),
    );
  } catch {
    workerUserOptions.value = [];
  } finally {
    workerUserLoading.value = false;
  }
}

watch(
  () => form.communityId,
  (nextCommId, prevCommId) => {
    if (!dialogVisible.value || nextCommId === prevCommId) return;
    form.userId = null;
    loadBindableWorkerUsers(nextCommId, editingOriginalUserId.value);
  },
);

async function fetchStaffList() {
  loading.value = true;
  try {
    const res = await pageStaffApi({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword.trim() || undefined,
      serviceStatus: query.serviceStatus || undefined,
      skillCode: query.skillCode || undefined,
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

function handleSearch() {
  query.pageNum = 1;
  fetchStaffList();
}

function handleReset() {
  query.keyword = '';
  query.serviceStatus = '';
  query.skillCode = '';
  query.communityId = undefined;
  query.pageNum = 1;
  fetchStaffList();
}

function openCreateDialog() {
  editingId.value = null;
  editingOriginalUserId.value = null;
  const defaultCommunityId = isAreaAdmin.value
    ? communityList.value[0]?.id
    : (authStore.user?.communityId ?? undefined);
  Object.assign(form, {
    userId: null,
    communityId: defaultCommunityId,
    staffName: '',
    phone: '',
    gender: 2,
    jobTitle: '社区养老护理员',
    workYears: 1,
    serviceStatus: 'ACTIVE',
  });
  dialogVisible.value = true;
  loadBindableWorkerUsers(defaultCommunityId, null);
}

function openEditDialog(row: StaffVO) {
  editingId.value = row.id;
  editingOriginalUserId.value = row.userId ?? null;
  Object.assign(form, {
    userId: row.userId ?? null,
    communityId: row.communityId,
    staffName: row.staffName,
    phone: row.phone,
    gender: row.gender,
    jobTitle: row.jobTitle,
    workYears: row.workYears,
    serviceStatus: row.serviceStatus,
  });
  dialogVisible.value = true;
  loadBindableWorkerUsers(row.communityId, row.userId ?? null);
}

async function handleSubmit() {
  const valid = await formRef.value?.validate().catch(() => false);
  if (!valid) return;

  submitting.value = true;
  try {
    if (editingId.value) {
      const shouldClearUserId = form.userId == null && editingOriginalUserId.value != null;
      const payload: StaffUpdateRequest = {
        userId: form.userId ?? null,
        clearUserId: shouldClearUserId || undefined,
        communityId: isAreaAdmin.value ? form.communityId : undefined,
        staffName: form.staffName.trim(),
        phone: form.phone.trim(),
        gender: form.gender,
        jobTitle: form.jobTitle.trim(),
        workYears: form.workYears,
        serviceStatus: form.serviceStatus,
      };
      await updateStaffApi(editingId.value, payload);
      ElMessage.success('服务人员档案已更新');
    } else {
      const payload: StaffCreateRequest = {
        userId: form.userId ?? null,
        communityId: isAreaAdmin.value ? form.communityId : authStore.user?.communityId,
        staffName: form.staffName.trim(),
        phone: form.phone.trim(),
        gender: form.gender,
        jobTitle: form.jobTitle.trim(),
        workYears: form.workYears,
        serviceStatus: form.serviceStatus,
      };
      await createStaffApi(payload);
      ElMessage.success('新增服务人员成功');
    }
    dialogVisible.value = false;
    await fetchStaffList();
  } catch {
    // 统一由拦截器提示
  } finally {
    submitting.value = false;
  }
}

async function handleStatusChange(row: StaffVO, nextStatus: string) {
  if (nextStatus === row.serviceStatus) return;
  const prevStatus = row.serviceStatus;
  row.serviceStatus = nextStatus;
  try {
    await updateStaffStatusApi(row.id, nextStatus);
    ElMessage.success(`已切换为「${StaffServiceStatusLabelMap[nextStatus] || nextStatus}」`);
  } catch {
    row.serviceStatus = prevStatus;
  }
}

async function openSkillDialog(row: StaffVO) {
  skillTargetStaff.value = row;
  try {
    const [skillRes, detailRes] = await Promise.all([
      listServiceSkillsApi({ includeDisabled: false }),
      getStaffDetailApi(row.id),
    ]);
    enabledSkillList.value = skillRes.data;
    const currentSkills = detailRes.data.skills ?? [];
    selectedSkillIds.value = currentSkills.map((s) => s.skillId);
    const nextMap: Record<number, string> = {};
    for (const s of currentSkills) {
      nextMap[s.skillId] = s.certLevel || 'STANDARD';
    }
    skillCertLevelMap.value = nextMap;
    skillDialogVisible.value = true;
  } catch {
    // 统一由拦截器提示
  }
}

function handleSkillSelectionChange(ids: number[]) {
  const nextMap = { ...skillCertLevelMap.value };
  for (const id of ids) {
    if (!nextMap[id]) {
      nextMap[id] = 'STANDARD';
    }
  }
  skillCertLevelMap.value = nextMap;
}

async function handleSkillSubmit() {
  if (!skillTargetStaff.value) return;
  skillSubmitting.value = true;
  try {
    const skills = selectedSkillIds.value.map((skillId) => ({
      skillId,
      certLevel: (skillCertLevelMap.value[skillId] || 'STANDARD').trim() || 'STANDARD',
    }));
    await replaceStaffSkillsApi(skillTargetStaff.value.id, { skills });
    ElMessage.success('技能关联配置已保存');
    skillDialogVisible.value = false;
    await fetchStaffList();
  } catch {
    // 统一由拦截器提示
  } finally {
    skillSubmitting.value = false;
  }
}

onMounted(async () => {
  await Promise.all([loadOptions(), fetchStaffList()]);
});
</script>

<template>
  <PageContainer title="服务人员" description="管理社区上门服务人员的岗位信息、资质技能及在岗状态">
    <template #actions>
      <el-button
        v-permission="'staff:profile:write'"
        type="primary"
        :icon="Plus"
        @click="openCreateDialog"
      >
        新增服务人员
      </el-button>
    </template>

    <FilterCard>
      <el-input
        v-model="query.keyword"
        placeholder="搜索姓名、工号、手机号或岗位"
        clearable
        style="width: 230px"
        @keyup.enter="handleSearch"
      >
        <template #prefix>
          <el-icon><Search /></el-icon>
        </template>
      </el-input>

      <el-select
        v-model="query.serviceStatus"
        placeholder="在岗状态"
        clearable
        style="width: 120px"
        @change="handleSearch"
      >
        <el-option
          v-for="(label, code) in StaffServiceStatusLabelMap"
          :key="code"
          :label="label"
          :value="code"
        />
      </el-select>

      <el-select
        v-model="query.skillCode"
        placeholder="按持有技能筛选"
        clearable
        style="width: 170px"
        @change="handleSearch"
      >
        <el-option
          v-for="sk in enabledSkillList"
          :key="sk.skillCode"
          :label="sk.skillName"
          :value="sk.skillCode"
        />
      </el-select>

      <el-select
        v-if="isAreaAdmin"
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
      @update:page-num="fetchStaffList"
      @update:page-size="handleSearch"
    >
        <el-table-column prop="staffCode" label="工号" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono-code">{{ row.staffCode }}</span>
          </template>
        </el-table-column>
        <el-table-column label="姓名" min-width="115" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="name-cell">
              <span class="staff-name">{{ row.staffName }}</span>
              <span class="sub-text">{{ row.gender === 1 ? '男' : '女' }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="所属社区与电话" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <div>{{ row.communityName }}</div>
            <div class="sub-text num-tabular">{{ row.phone }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="jobTitle" label="岗位" min-width="135" show-overflow-tooltip />
        <el-table-column label="从业年限" width="95" align="center">
          <template #default="{ row }">
            <span class="num-tabular">{{ row.workYears }} 年</span>
          </template>
        </el-table-column>
        <el-table-column label="综合评分" width="105" align="center">
          <template #default="{ row }">
            <span class="rating-cell">
              <el-icon class="rating-star"><StarFilled /></el-icon>
              <span class="rating-score num-tabular">{{ Number(row.avgRating ?? 5).toFixed(2) }}</span>
            </span>
          </template>
        </el-table-column>
        <el-table-column label="在岗状态" min-width="110">
          <template #default="{ row }">
            <el-dropdown
              v-if="canWrite"
              trigger="click"
              @command="(val: string) => handleStatusChange(row, val)"
            >
              <button type="button" class="status-switch-trigger" title="点击切换在岗状态">
                <StatusDot
                  :label="StaffServiceStatusLabelMap[row.serviceStatus] || row.serviceStatus"
                  :tone="statusTone(row.serviceStatus)"
                />
                <el-icon class="status-arrow"><ArrowDown /></el-icon>
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item
                    v-for="(label, code) in StaffServiceStatusLabelMap"
                    :key="code"
                    :command="code"
                    :disabled="code === row.serviceStatus"
                  >
                    {{ label }}
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
            <StatusDot
              v-else
              :label="StaffServiceStatusLabelMap[row.serviceStatus] || row.serviceStatus"
              :tone="statusTone(row.serviceStatus)"
            />
          </template>
        </el-table-column>
        <el-table-column label="持有技能" min-width="190">
          <template #default="{ row }">
            <div v-if="row.skills && row.skills.length" class="skill-tags">
              <el-tag size="small" type="info" effect="plain">
                {{ formatSkillTag(row.skills[0]) }}
              </el-tag>
              <el-tooltip
                v-if="row.skills.length > 1"
                :content="formatAllSkillsTooltip(row.skills)"
                placement="top"
              >
                <el-tag size="small" type="info" effect="light" class="skill-more-tag">
                  +{{ row.skills.length - 1 }}
                </el-tag>
              </el-tooltip>
            </div>
            <span v-else class="sub-text">暂未配置技能</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button
              v-permission="'staff:profile:write'"
              link
              type="primary"
              @click="openEditDialog(row)"
            >
              编辑
            </el-button>
            <el-button
              v-permission="'staff:profile:write'"
              link
              type="primary"
              @click="openSkillDialog(row)"
            >
              分配技能
            </el-button>
          </template>
        </el-table-column>
    </DataTableCard>

    <!-- 新增/编辑人员弹窗 -->
    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="580px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px">
        <div class="form-section-title">基本信息</div>
        <el-row :gutter="16">
          <el-col :span="24">
            <el-form-item label="所属社区" prop="communityId">
              <el-select
                v-model="form.communityId"
                :disabled="!isAreaAdmin"
                placeholder="请选择社区"
                style="width: 100%"
              >
                <el-option
                  v-for="item in communityList"
                  :key="item.id"
                  :label="item.communityName"
                  :value="item.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="关联登录账号">
              <el-select
                v-model="form.userId"
                clearable
                filterable
                :loading="workerUserLoading"
                placeholder="选填，绑定同社区未关联档案的上门服务人员账号"
                style="width: 100%"
              >
                <el-option
                  v-for="u in workerUserOptions"
                  :key="u.id"
                  :label="`${u.realName || u.username}（${u.username}${u.phone ? ' · ' + u.phone : ''}）`"
                  :value="u.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="人员姓名" prop="staffName">
              <el-input v-model="form.staffName" maxlength="50" placeholder="请输入姓名" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="联系电话" prop="phone">
              <el-input v-model="form.phone" maxlength="11" placeholder="11位手机号" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="性别">
              <el-radio-group v-model="form.gender">
                <el-radio :value="2">女</el-radio>
                <el-radio :value="1">男</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="从业年限">
              <el-input-number v-model="form.workYears" :min="0" :max="60" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section-title">岗位与在岗状态</div>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="岗位名称" prop="jobTitle">
              <el-input v-model="form.jobTitle" maxlength="50" placeholder="如：高级养老护理员" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="在岗状态">
              <el-select v-model="form.serviceStatus" style="width: 100%">
                <el-option
                  v-for="(label, code) in StaffServiceStatusLabelMap"
                  :key="code"
                  :label="label"
                  :value="code"
                />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 技能分配弹窗 -->
    <el-dialog
      v-model="skillDialogVisible"
      :title="`分配技能 · ${skillTargetStaff?.staffName || ''}`"
      width="580px"
      destroy-on-close
    >
      <div class="skill-assign-body">
        <div class="assign-tip">
          勾选该服务人员具备的技能，并为已选技能设置对应的熟练度 / 证书级别（已选 {{ selectedSkillIds.length }} 项）：
        </div>
        <el-checkbox-group
          v-model="selectedSkillIds"
          class="cert-list"
          @change="handleSkillSelectionChange(selectedSkillIds)"
        >
          <div
            v-for="sk in enabledSkillList"
            :key="sk.id"
            class="cert-row"
            :class="{ 'is-checked': selectedSkillIds.includes(sk.id) }"
          >
            <el-checkbox :value="sk.id" class="cert-checkbox">
              <span class="cert-skill-name">{{ sk.skillName }}</span>
              <span class="sub-text mono-code" style="margin-left: 6px">{{ sk.skillCode }}</span>
            </el-checkbox>
            <el-select
              v-model="skillCertLevelMap[sk.id]"
              :disabled="!selectedSkillIds.includes(sk.id)"
              size="small"
              placeholder="熟练度"
              style="width: 140px"
            >
              <el-option
                v-for="opt in CERT_LEVEL_OPTIONS"
                :key="opt.value"
                :label="opt.label"
                :value="opt.value"
              />
            </el-select>
          </div>
        </el-checkbox-group>
        <div v-if="enabledSkillList.length === 0" class="empty-skill-tip">暂无可用的启用技能标签</div>
      </div>

      <template #footer>
        <el-button @click="skillDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="skillSubmitting" @click="handleSkillSubmit">
          保存技能配置
        </el-button>
      </template>
    </el-dialog>
  </PageContainer>
</template>

<style scoped>
.name-cell {
  display: flex;
  align-items: center;
  gap: var(--yilin-space-2);
}

.staff-name {
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.sub-text {
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.rating-cell {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.rating-star {
  font-size: 14px;
  color: #eab308;
}

.rating-score {
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.status-switch-trigger {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 6px;
  border: 1px solid transparent;
  border-radius: var(--yilin-radius-sm);
  background: transparent;
  cursor: pointer;
}

.status-switch-trigger:hover {
  border-color: var(--yilin-border);
  background: #f8fafc;
}

.status-arrow {
  font-size: 11px;
  color: var(--yilin-text-muted);
}

.skill-tags {
  display: flex;
  align-items: center;
  flex-wrap: nowrap;
  gap: var(--yilin-space-1);
}

.skill-more-tag {
  cursor: help;
}

.skill-assign-body {
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-3);
}

.assign-tip {
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
}

.cert-list {
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-2);
  max-height: 360px;
  overflow-y: auto;
}

.cert-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--yilin-space-3);
  padding: var(--yilin-space-2) var(--yilin-space-3);
  background: #f8fafc;
  border-radius: var(--yilin-radius-sm);
  border: 1px solid #e2e8f0;
  transition: border-color 0.15s ease, background-color 0.15s ease;
}

.cert-row.is-checked {
  background: var(--el-color-primary-light-9);
  border-color: var(--el-color-primary-light-7);
}

.cert-checkbox {
  flex: 1;
  min-width: 0;
}

.cert-skill-info {
  display: flex;
  flex-direction: column;
}

.cert-skill-name {
  font-size: var(--yilin-font-sm);
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.empty-skill-tip {
  padding: var(--yilin-space-4);
  text-align: center;
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-muted);
  background: #f8fafc;
  border-radius: var(--yilin-radius-sm);
}
</style>
