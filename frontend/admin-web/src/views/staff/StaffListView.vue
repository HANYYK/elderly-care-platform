<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { Plus, Refresh, Search } from '@element-plus/icons-vue';
import {
  CertLevelLabelMap,
  RoleCode,
  StaffServiceStatusLabelMap,
  type CommunityInfo,
  type ServiceSkillVO,
  type StaffCreateRequest,
  type StaffSkillVO,
  type StaffUpdateRequest,
  type StaffVO,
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
import { listCommunitiesApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';

const authStore = useAuthStore();
const isAdmin = computed(() => authStore.roles.includes(RoleCode.ADMIN));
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
const formRef = ref<FormInstance>();

const form = reactive({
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

const selectedSkillItems = computed(() => {
  const skillById = new Map(enabledSkillList.value.map((item) => [item.id, item]));
  return selectedSkillIds.value
    .map((id) => skillById.get(id))
    .filter((item): item is ServiceSkillVO => Boolean(item));
});

const CERT_LEVEL_OPTIONS = [
  { value: 'JUNIOR', label: 'JUNIOR · 初级' },
  { value: 'STANDARD', label: 'STANDARD · 标准' },
  { value: 'SENIOR', label: 'SENIOR · 高级' },
  { value: 'EXPERT', label: 'EXPERT · 资深专家' },
];

function statusTagType(status: string): 'success' | 'warning' | 'info' {
  if (status === 'ACTIVE') return 'success';
  if (status === 'LEAVE') return 'warning';
  return 'info';
}

function formatSkillTag(skill: StaffSkillVO): string {
  const levelLabel = CertLevelLabelMap[skill.certLevel] || skill.certLevel || '标准';
  return `${skill.skillName}（${levelLabel}）`;
}

async function loadOptions() {
  const [commRes, skillRes] = await Promise.all([
    listCommunitiesApi(),
    listServiceSkillsApi({ includeDisabled: false }),
  ]);
  communityList.value = commRes.data;
  enabledSkillList.value = skillRes.data;
}

async function fetchStaffList() {
  loading.value = true;
  try {
    const res = await pageStaffApi({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword.trim() || undefined,
      serviceStatus: query.serviceStatus || undefined,
      skillCode: query.skillCode || undefined,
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
  Object.assign(form, {
    communityId: isAdmin.value
      ? communityList.value[0]?.id
      : (authStore.user?.communityId ?? undefined),
    staffName: '',
    phone: '',
    gender: 2,
    jobTitle: '社区养老护理员',
    workYears: 1,
    serviceStatus: 'ACTIVE',
  });
  dialogVisible.value = true;
}

function openEditDialog(row: StaffVO) {
  editingId.value = row.id;
  Object.assign(form, {
    communityId: row.communityId,
    staffName: row.staffName,
    phone: row.phone,
    gender: row.gender,
    jobTitle: row.jobTitle,
    workYears: row.workYears,
    serviceStatus: row.serviceStatus,
  });
  dialogVisible.value = true;
}

async function handleSubmit() {
  const valid = await formRef.value?.validate().catch(() => false);
  if (!valid) return;

  submitting.value = true;
  try {
    if (editingId.value) {
      const payload: StaffUpdateRequest = {
        communityId: isAdmin.value ? form.communityId : undefined,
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
        communityId: isAdmin.value ? form.communityId : authStore.user?.communityId,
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
  } finally {
    skillSubmitting.value = false;
  }
}

onMounted(async () => {
  await Promise.all([loadOptions(), fetchStaffList()]);
});
</script>

<template>
  <div class="page-wrap">
    <div class="yilin-card toolbar-card">
      <div class="filter-row">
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

      <el-button
        v-permission="'staff:profile:write'"
        type="primary"
        :icon="Plus"
        @click="openCreateDialog"
      >
        新增服务人员
      </el-button>
    </div>

    <div class="yilin-card table-card">
      <el-table v-loading="loading" :data="tableData" stripe style="width: 100%">
        <el-table-column prop="staffCode" label="工号" width="120" />
        <el-table-column label="姓名" min-width="115">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="staff-name">{{ row.staffName }}</span>
              <el-tag size="small" type="info" effect="plain">
                {{ row.gender === 1 ? '男' : '女' }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="所属社区与电话" min-width="155">
          <template #default="{ row }">
            <div>{{ row.communityName }}</div>
            <div class="sub-text">{{ row.phone }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="jobTitle" label="岗位" min-width="135" />
        <el-table-column label="从业年限" width="95" align="center">
          <template #default="{ row }">{{ row.workYears }} 年</template>
        </el-table-column>
        <el-table-column label="综合评分" width="100" align="center">
          <template #default="{ row }">
            <span class="rating-score">{{ Number(row.avgRating ?? 5).toFixed(2) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="在岗状态" width="120" align="center">
          <template #default="{ row }">
            <el-select
              v-if="canWrite"
              :model-value="row.serviceStatus"
              size="small"
              style="width: 92px"
              @change="(val: string) => handleStatusChange(row, val)"
            >
              <el-option
                v-for="(label, code) in StaffServiceStatusLabelMap"
                :key="code"
                :label="label"
                :value="code"
              />
            </el-select>
            <el-tag v-else :type="statusTagType(row.serviceStatus)" size="small">
              {{ StaffServiceStatusLabelMap[row.serviceStatus] || row.serviceStatus }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="技能标签组" min-width="240">
          <template #default="{ row }">
            <div v-if="row.skills && row.skills.length" class="skill-tags">
              <el-tag
                v-for="sk in row.skills"
                :key="sk.skillId"
                size="small"
                type="primary"
                effect="light"
              >
                {{ formatSkillTag(sk) }}
              </el-tag>
            </div>
            <span v-else class="sub-text">暂未配置技能</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="155" fixed="right">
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
              type="success"
              @click="openSkillDialog(row)"
            >
              分配技能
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
          @current-change="fetchStaffList"
          @size-change="handleSearch"
        />
      </div>
    </div>

    <!-- 新增/编辑人员弹窗 -->
    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="540px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px">
        <el-form-item label="所属社区" prop="communityId">
          <el-select
            v-model="form.communityId"
            :disabled="!isAdmin"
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

        <el-row :gutter="12">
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
        </el-row>

        <el-row :gutter="12">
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

        <el-row :gutter="12">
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
        <div class="assign-tip">选择该服务人员具备的启用技能，并可分别配置熟练度 / 证书级别：</div>
        <el-select
          v-model="selectedSkillIds"
          multiple
          filterable
          placeholder="请选择一项或多项技能"
          style="width: 100%"
          @change="handleSkillSelectionChange"
        >
          <el-option
            v-for="sk in enabledSkillList"
            :key="sk.id"
            :label="`${sk.skillName}（${sk.skillCode}）`"
            :value="sk.id"
          />
        </el-select>

        <div v-if="selectedSkillItems.length" class="cert-list">
          <div v-for="sk in selectedSkillItems" :key="sk.id" class="cert-row">
            <div class="cert-skill-info">
              <span class="cert-skill-name">{{ sk.skillName }}</span>
              <span class="sub-text">{{ sk.skillCode }}</span>
            </div>
            <el-select
              v-model="skillCertLevelMap[sk.id]"
              filterable
              allow-create
              default-first-option
              placeholder="证书/熟练度级别"
              style="width: 210px"
            >
              <el-option
                v-for="opt in CERT_LEVEL_OPTIONS"
                :key="opt.value"
                :label="opt.label"
                :value="opt.value"
              />
            </el-select>
          </div>
        </div>
        <div v-else class="empty-skill-tip">未勾选技能时保存将清空该人员的技能关联</div>
      </div>

      <template #footer>
        <el-button @click="skillDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="skillSubmitting" @click="handleSkillSubmit">
          保存技能配置
        </el-button>
      </template>
    </el-dialog>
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
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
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

.name-cell {
  display: flex;
  align-items: center;
  gap: 6px;
}

.staff-name {
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.sub-text {
  font-size: 12px;
  color: var(--yilin-text-muted);
}

.rating-score {
  font-weight: 600;
  color: #d97706;
}

.skill-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.skill-assign-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.assign-tip {
  font-size: 13px;
  color: var(--yilin-text-secondary);
}

.cert-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px;
  background: #f8fafc;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
}

.cert-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.cert-skill-info {
  display: flex;
  flex-direction: column;
}

.cert-skill-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.empty-skill-tip {
  padding: 14px;
  text-align: center;
  font-size: 13px;
  color: var(--yilin-text-muted);
  background: #f8fafc;
  border-radius: 8px;
}
</style>
