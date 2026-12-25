<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus';
import { Download, Plus, Refresh, Search } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import CommunityFilter from './CommunityFilter.vue';
import FilterCard from '@/components/FilterCard.vue';
import DataTableCard from '@/components/DataTableCard.vue';
import StatusDot from '@/components/StatusDot.vue';
import {
  CareLevelLabelMap,
  CareLevelToneMap,
  formatTodayYmd,
  LivingStatusLabelMap,
  RoleCode,
  type CommunityInfo,
  type ElderProfileCreateRequest,
  type ElderProfileUpdateRequest,
  type ElderProfileVO,
  type UserVO,
} from '@shared/index';
import {
  getElderApi,
  createElderApi,
  deleteElderApi,
  exportEldersCsvApi,
  pageEldersApi,
  updateElderApi,
} from '@/api/elder';
import { listCommunitiesApi, pageUsersApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';

const authStore = useAuthStore();
const isAreaAdmin = computed(() => authStore.roles.includes(RoleCode.AREA_ADMIN));

const loading = ref(false);
const exporting = ref(false);
const submitting = ref(false);
const total = ref(0);
const tableData = ref<ElderProfileVO[]>([]);
const communityList = ref<CommunityInfo[]>([]);

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  communityId: undefined as number | undefined,
  careLevel: '',
  livingStatus: '',
  status: undefined as number | undefined,
});

const dialogVisible = ref(false);
const editingId = ref<number | null>(null);
const editingOriginalUserId = ref<number | null>(null);
const formRef = ref<FormInstance>();
const elderUserLoading = ref(false);
const elderUserOptions = ref<UserVO[]>([]);

const form = reactive({
  elderCode: '',
  userId: null as number | null,
  communityId: null as number | null,
  name: '',
  gender: 1,
  birthDate: '' as string,
  idCardMasked: '',
  phone: '',
  address: '',
  livingStatus: 'WITH_FAMILY',
  careLevel: 'SELF_CARE',
  healthTags: '',
  emergencyContactName: '',
  emergencyContactPhone: '',
  status: 1,
});

const dialogTitle = computed(() => (editingId.value ? '编辑老人档案' : '新增老人档案'));

const formRules = computed<FormRules>(() => ({
  communityId: isAreaAdmin.value
    ? [{ required: true, message: '请选择所属社区', trigger: 'change' }]
    : [],
  name: [{ required: true, message: '请输入老人姓名', trigger: 'blur' }],
  gender: [{ required: true, message: '请选择性别', trigger: 'change' }],
  idCardMasked: [
    {
      validator: (_rule, value: string, callback) => {
        if (!value || !value.trim()) {
          callback();
          return;
        }
        const val = value.trim();
        if (/^\d{17}[\dXx]$/.test(val) || /^\d{15}$/.test(val) || !val.includes('*')) {
          callback(new Error('请仅提交脱敏证件号（如 310101********0001）'));
          return;
        }
        callback();
      },
      trigger: 'blur',
    },
  ],
  phone: [
    { pattern: /^$|^1[3-9]\d{9}$/, message: '请输入正确的11位手机号或留空', trigger: 'blur' },
  ],
  address: [{ required: true, message: '请输入居住详细地址', trigger: 'blur' }],
  livingStatus: [{ required: true, message: '请选择居住情况', trigger: 'change' }],
  careLevel: [{ required: true, message: '请选择照护等级', trigger: 'change' }],
  emergencyContactPhone: [
    { pattern: /^$|^1[3-9]\d{9}$/, message: '请输入正确的紧急联系人手机号', trigger: 'blur' },
  ],
}));

function calcAge(birthDate: string | null): string {
  if (!birthDate) return '-';
  const birth = new Date(birthDate);
  if (Number.isNaN(birth.getTime())) return '-';
  const now = new Date();
  let age = now.getFullYear() - birth.getFullYear();
  const monthDiff = now.getMonth() - birth.getMonth();
  if (monthDiff < 0 || (monthDiff === 0 && now.getDate() < birth.getDate())) {
    age -= 1;
  }
  return age >= 0 ? `${age}岁` : '-';
}

const pageActiveCount = computed(() => tableData.value.filter((item) => item.status === 1).length);
const pageIntensiveCount = computed(
  () => tableData.value.filter((item) => item.careLevel === 'MODERATE' || item.careLevel === 'SEVERE').length,
);

function careTone(level: string) {
  return CareLevelToneMap[level] ?? 'info';
}

async function loadCommunities() {
  if (!isAreaAdmin.value) return;
  try {
    const res = await listCommunitiesApi();
    communityList.value = res.data;
  } catch {
    // 统一由拦截器提示
  }
}

async function loadBindableElderUsers(communityId: number | null, currentBoundUserId: number | null) {
  elderUserLoading.value = true;
  try {
    const [usersRes, eldersRes] = await Promise.all([
      pageUsersApi({
        pageNum: 1,
        pageSize: 100,
        roleCode: RoleCode.ELDER,
        communityId: isAreaAdmin.value ? (communityId ?? undefined) : undefined,
      }),
      pageEldersApi({
        pageNum: 1,
        pageSize: 100,
        communityId: isAreaAdmin.value ? (communityId ?? undefined) : undefined,
      }),
    ]);
    const occupiedUserIds = new Set<number>();
    for (const item of eldersRes.data.records) {
      if (item.userId != null && item.userId !== currentBoundUserId) {
        occupiedUserIds.add(item.userId);
      }
    }
    elderUserOptions.value = usersRes.data.records.filter(
      (u) =>
        (communityId == null || u.communityId === communityId) &&
        !occupiedUserIds.has(u.id),
    );
  } catch {
    elderUserOptions.value = [];
  } finally {
    elderUserLoading.value = false;
  }
}

watch(
  () => form.communityId,
  (nextCommId, prevCommId) => {
    if (!dialogVisible.value || nextCommId === prevCommId) return;
    form.userId = null;
    loadBindableElderUsers(nextCommId, editingOriginalUserId.value);
  },
);

let latestRequest = 0;
async function fetchElders() {
  const requestId = ++latestRequest;
  loading.value = true;
  try {
    const res = await pageEldersApi({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword.trim() || undefined,
      careLevel: query.careLevel || undefined,
      livingStatus: query.livingStatus || undefined,
      status: query.status,
      communityId: isAreaAdmin.value ? query.communityId : undefined,
    });
    if (requestId !== latestRequest) return;
    tableData.value = res.data.records;
    total.value = res.data.total;
  } catch {
    if (requestId !== latestRequest) return;
    tableData.value = [];
    total.value = 0;
    // 统一由拦截器提示
  } finally {
    if (requestId === latestRequest) loading.value = false;
  }
}

function handleSearch() {
  query.pageNum = 1;
  fetchElders();
}

function handleReset() {
  query.keyword = '';
  query.communityId = undefined;
  query.careLevel = '';
  query.livingStatus = '';
  query.status = undefined;
  query.pageNum = 1;
  fetchElders();
}

async function handleExportCsv() {
  if (exporting.value) return;
  exporting.value = true;
  try {
    const choice=await ElMessageBox.prompt('请输入用途编号，1 回访、2 排班、3 统计报表','导出脱敏数据',
      {inputPattern:/^[123]$/,inputErrorMessage:'请选择 1、2 或 3'}).catch(()=>null);
    if (!choice) return;
    const purpose=['','FOLLOW_UP','SCHEDULING','REPORT'][Number(choice.value)];
    const blob = await exportEldersCsvApi(purpose,{
      keyword: query.keyword.trim() || undefined,
      careLevel: query.careLevel || undefined,
      livingStatus: query.livingStatus || undefined,
      status: query.status,
      communityId: isAreaAdmin.value ? query.communityId : undefined,
    });
    const url = URL.createObjectURL(blob);
    try {
      const link = document.createElement('a');
      link.href = url;
      link.download = `elders_${formatTodayYmd()}.csv`;
      document.body.appendChild(link);
      link.click();
      document.body.removeChild(link);
    } finally {
      URL.revokeObjectURL(url);
    }
    ElMessage.success('老人档案 CSV 导出成功');
  } catch {
    // 拦截器已统一提示错误信息
  } finally {
    exporting.value = false;
  }
}

function openCreate() {
  editingId.value = null;
  editingOriginalUserId.value = null;
  const defaultCommunityId = isAreaAdmin.value
    ? (query.communityId ?? communityList.value[0]?.id ?? null)
    : (authStore.user?.communityId ?? null);
  Object.assign(form, {
    elderCode: '',
    userId: null,
    communityId: defaultCommunityId,
    name: '',
    gender: 1,
    birthDate: '',
    idCardMasked: '',
    phone: '',
    address: '',
    livingStatus: 'WITH_FAMILY',
    careLevel: 'SELF_CARE',
    healthTags: '',
    emergencyContactName: '',
    emergencyContactPhone: '',
    status: 1,
  });
  dialogVisible.value = true;
  loadBindableElderUsers(defaultCommunityId, null);
}

const contact=ref<ElderProfileVO|null>(null);
let active=0;
async function viewContact(id:number){
  const request=++active;
  const response=await getElderApi(id);
  if(request!==active)return;
  contact.value=response.data;
  window.setTimeout(()=>{if(request===active)contact.value=null},60000);
}
async function openEdit(selected: ElderProfileVO) {
  const { data:row }=await getElderApi(selected.id);
  editingId.value = row.id;
  editingOriginalUserId.value = row.userId ?? null;
  Object.assign(form, {
    elderCode: row.elderCode,
    userId: row.userId ?? null,
    communityId: row.communityId,
    name: row.name,
    gender: row.gender,
    birthDate: row.birthDate ?? '',
    idCardMasked: row.idCardMasked ?? '',
    phone: row.phone ?? '',
    address: row.address,
    livingStatus: row.livingStatus,
    careLevel: row.careLevel,
    healthTags: row.healthTags ?? '',
    emergencyContactName: row.emergencyContactName ?? '',
    emergencyContactPhone: row.emergencyContactPhone ?? '',
    status: row.status,
  });
  dialogVisible.value = true;
  loadBindableElderUsers(row.communityId, row.userId ?? null);
}

async function handleSubmit() {
  if (!formRef.value) return;
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) return;

  submitting.value = true;
  try {
    if (editingId.value) {
      const shouldClearUserId = form.userId == null && editingOriginalUserId.value != null;
      const payload: ElderProfileUpdateRequest = {
        userId: form.userId ?? null,
        clearUserId: shouldClearUserId || undefined,
        communityId: isAreaAdmin.value ? form.communityId : undefined,
        name: form.name.trim(),
        gender: form.gender,
        birthDate: form.birthDate || null,
        idCardMasked: form.idCardMasked.trim() || undefined,
        phone: form.phone.trim() || undefined,
        address: form.address.trim(),
        livingStatus: form.livingStatus,
        careLevel: form.careLevel,
        healthTags: form.healthTags.trim() || undefined,
        emergencyContactName: form.emergencyContactName.trim() || undefined,
        emergencyContactPhone: form.emergencyContactPhone.trim() || undefined,
        status: form.status,
      };
      await updateElderApi(editingId.value, payload);
      ElMessage.success('更新老人档案成功');
    } else {
      const payload: ElderProfileCreateRequest = {
        userId: form.userId ?? null,
        communityId: isAreaAdmin.value ? form.communityId : undefined,
        name: form.name.trim(),
        gender: form.gender,
        birthDate: form.birthDate || null,
        idCardMasked: form.idCardMasked.trim() || undefined,
        phone: form.phone.trim() || undefined,
        address: form.address.trim(),
        livingStatus: form.livingStatus,
        careLevel: form.careLevel,
        healthTags: form.healthTags.trim() || undefined,
        emergencyContactName: form.emergencyContactName.trim() || undefined,
        emergencyContactPhone: form.emergencyContactPhone.trim() || undefined,
        status: form.status,
      };
      await createElderApi(payload);
      ElMessage.success('新增老人档案成功');
    }
    dialogVisible.value = false;
    await fetchElders();
  } catch {
    // 统一由拦截器提示
  } finally {
    submitting.value = false;
  }
}

async function handleDelete(row: ElderProfileVO) {
  try {
    await ElMessageBox.confirm(`确认删除「${row.communityName}」的老人「${row.name}（${row.elderCode}）」的档案吗？`, '删除确认', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
    });
    await deleteElderApi(row.id);
    ElMessage.success('删除档案成功');
    if (tableData.value.length === 1 && query.pageNum > 1) {
      query.pageNum -= 1;
    }
    await fetchElders();
  } catch {
    // 取消或服务端拦截提示
  }
}

onMounted(async () => {
  await Promise.all([loadCommunities(), fetchElders()]);
});
</script>

<template>
  <PageContainer title="老人档案">
    <template #actions>
      <el-button v-permission="'elder:profile:export'"
        :icon="Download"
        :loading="exporting"
        @click="handleExportCsv"
      >
        导出 CSV
      </el-button>
      <el-button
        v-permission="'elder:profile:write'"
        type="primary"
        :icon="Plus"
        @click="openCreate"
      >
        新增档案
      </el-button>
    </template>

    <template #stats>
      <div class="stat-mini yilin-card">
        <span class="stat-label">档案总计</span>
        <strong class="stat-value num-tabular">{{ total }}</strong>
      </div>
      <div class="stat-mini yilin-card">
        <span class="stat-label">本页在管</span>
        <strong class="stat-value num-tabular">{{ pageActiveCount }}</strong>
      </div>
      <div class="stat-mini yilin-card">
        <span class="stat-label">本页中重度照护</span>
        <strong class="stat-value num-tabular">{{ pageIntensiveCount }}</strong>
      </div>
    </template>

    <FilterCard>
      <CommunityFilter
        :model-value="query.communityId"
        :communities="communityList"
        @update:model-value="query.communityId = $event; handleSearch()"
      />
      <el-input
        v-model="query.keyword"
        placeholder="搜索姓名 / 电话 / 档案编号"
        clearable
        style="width: 220px"
        @keyup.enter="handleSearch"
      />
      <el-select v-model="query.careLevel" placeholder="照护等级" clearable style="width: 135px">
        <el-option
          v-for="(label, code) in CareLevelLabelMap"
          :key="code"
          :label="label"
          :value="code"
        />
      </el-select>
      <el-select v-model="query.livingStatus" placeholder="居住情况" clearable style="width: 135px">
        <el-option
          v-for="(label, code) in LivingStatusLabelMap"
          :key="code"
          :label="label"
          :value="code"
        />
      </el-select>
      <el-select v-model="query.status" placeholder="档案状态" clearable style="width: 120px">
        <el-option label="在管" :value="1" />
        <el-option label="停用" :value="0" />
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
      @update:page-num="fetchElders"
      @update:page-size="handleSearch"
    >
        <el-table-column prop="communityName" label="所属社区" min-width="130" show-overflow-tooltip />
        <el-table-column prop="elderCode" label="档案编号" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono-code">{{ row.elderCode }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="name" label="姓名" min-width="96" show-overflow-tooltip />
        <el-table-column label="性别" width="66" align="center">
          <template #default="{ row }">{{ row.gender === 1 ? '男' : '女' }}</template>
        </el-table-column>
        <el-table-column label="年龄" width="72" align="center">
          <template #default="{ row }">{{ calcAge(row.birthDate) }}</template>
        </el-table-column>
        <el-table-column label="居住情况" min-width="100" show-overflow-tooltip>
          <template #default="{ row }">
            {{ LivingStatusLabelMap[row.livingStatus] ?? row.livingStatus }}
          </template>
        </el-table-column>
        <el-table-column label="照护等级" min-width="110">
          <template #default="{ row }">
            <StatusDot
              :label="CareLevelLabelMap[row.careLevel] ?? row.careLevel"
              :tone="careTone(row.careLevel)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="phone" label="联系电话" min-width="130" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="num-tabular">{{ row.phone || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" min-width="100">
          <template #default="{ row }">
            <StatusDot
              :label="row.status === 1 ? '在管' : '停用'"
              :tone="row.status === 1 ? 'success' : 'info'"
            />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="172" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'privacy:sensitive:view'" link type="primary" @click="viewContact(row.id)">查看</el-button>
            <el-button
              v-permission="'elder:profile:write'"
              link
              type="primary"
              @click="openEdit(row)"
            >
              编辑
            </el-button>
            <el-button
              v-permission="'elder:profile:write'"
              link
              type="danger"
              @click="handleDelete(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
    </DataTableCard>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="640px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px">
        <div class="form-section-title">基本信息</div>
        <el-row :gutter="16">
          <el-col v-if="editingId" :span="12">
            <el-form-item label="档案编号">
              <el-input :model-value="form.elderCode" disabled />
            </el-form-item>
          </el-col>
          <el-col :span="editingId ? 12 : 24">
            <el-form-item label="所属社区" prop="communityId">
              <el-select
                v-if="isAreaAdmin"
                v-model="form.communityId"
                placeholder="请选择所属社区"
                style="width: 100%"
              >
                <el-option
                  v-for="c in communityList"
                  :key="c.id"
                  :label="c.communityName"
                  :value="c.id"
                />
              </el-select>
              <el-input v-else :model-value="authStore.user?.communityName || '当前社区'" disabled />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="老人姓名" prop="name">
              <el-input v-model="form.name" placeholder="请输入姓名" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="性别" prop="gender">
              <el-radio-group v-model="form.gender">
                <el-radio :value="1">男</el-radio>
                <el-radio :value="2">女</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="出生日期">
              <el-date-picker
                v-model="form.birthDate"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="选择出生日期"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="联系电话" prop="phone">
              <el-input v-model="form.phone" placeholder="选填，11位手机号" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="关联登录账号">
              <el-select
                v-model="form.userId"
                clearable
                filterable
                :loading="elderUserLoading"
                placeholder="选填，绑定同社区未关联档案的老人账号"
                style="width: 100%"
              >
                <el-option
                  v-for="u in elderUserOptions"
                  :key="u.id"
                  :label="`${u.realName || u.username}（${u.username}${u.phone ? ' · ' + u.phone : ''}）`"
                  :value="u.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="脱敏证件号" prop="idCardMasked">
              <el-input
                v-model="form.idCardMasked"
                placeholder="仅填脱敏证件号，如 310101********0001"
              />
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section-title">居住照护</div>
        <el-row :gutter="16">
          <el-col :span="24">
            <el-form-item label="居住地址" prop="address">
              <el-input v-model="form.address" placeholder="请输入详细上门地址" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="居住情况" prop="livingStatus">
              <el-select v-model="form.livingStatus" style="width: 100%">
                <el-option
                  v-for="(label, code) in LivingStatusLabelMap"
                  :key="code"
                  :label="label"
                  :value="code"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="照护等级" prop="careLevel">
              <el-select v-model="form.careLevel" style="width: 100%">
                <el-option
                  v-for="(label, code) in CareLevelLabelMap"
                  :key="code"
                  :label="label"
                  :value="code"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="关注标签">
              <el-input v-model="form.healthTags" placeholder="非医疗诊断，如：低盐饮食,助浴防滑" />
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section-title">紧急联系</div>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="紧急联系人">
              <el-input v-model="form.emergencyContactName" placeholder="姓名" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="紧急电话" prop="emergencyContactPhone">
              <el-input v-model="form.emergencyContactPhone" placeholder="11位手机号" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="档案状态">
              <el-radio-group v-model="form.status">
                <el-radio :value="1">在管</el-radio>
                <el-radio :value="0">停用</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>
    <el-dialog :model-value="!!contact" title="档案联系方式" width="420px" @close="contact=null;active++">
      <template v-if="contact">
        <p>{{contact.name}} · {{contact.phone}}</p>
        <p>{{contact.address}}</p>
        <p>紧急联系人 {{contact.emergencyContactName}} {{contact.emergencyContactPhone}}</p>
        <small>本次访问已记录，60 秒后自动隐藏。</small>
      </template>
    </el-dialog>
  </PageContainer>
</template>

<style scoped>
.stat-mini {
  padding: var(--yilin-space-3) var(--yilin-space-4);
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--yilin-space-2);
}

.stat-label {
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
}

.stat-value {
  font-size: var(--yilin-font-xl);
  font-weight: 700;
  color: var(--yilin-text-primary);
}
</style>
