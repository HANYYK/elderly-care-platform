<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus';
import { Lock, Plus, Refresh, Search } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import FilterCard from '@/components/FilterCard.vue';
import DataTableCard from '@/components/DataTableCard.vue';
import StatusDot from '@/components/StatusDot.vue';
import {
  formatDateTime,
  RoleLabelMap,
  type CommunityInfo,
  type RoleVO,
  type UserCreateRequest,
  type UserUpdateRequest,
  type UserVO,
} from '@shared/index';
import {
  createUserApi,
  deleteUserApi,
  listCommunitiesApi,
  listRolesApi,
  pageUsersApi,
  updateUserApi,
  updateUserStatusApi,
} from '@/api/system';
import { useAuthStore } from '@/stores/auth';

const authStore = useAuthStore();
const isAreaAdmin = computed(() => authStore.isAreaAdmin);
const currentUserId = computed(() => authStore.user?.id ?? null);
const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d)\S{8,32}$/;

const assignableRoles = computed(() =>
  roleList.value.filter((r) =>
    isAreaAdmin.value ? r.roleCode === 'DISPATCHER' : ['WORKER', 'ELDER', 'FAMILY'].includes(r.roleCode),
  ),
);

const filterRoleOptions = computed(() =>
  isAreaAdmin.value
    ? roleList.value
    : roleList.value.filter((r) => ['WORKER', 'ELDER', 'FAMILY'].includes(r.roleCode)),
);

const loading = ref(false);
const submitting = ref(false);
const total = ref(0);
const tableData = ref<UserVO[]>([]);
const roleList = ref<RoleVO[]>([]);
const communityList = ref<CommunityInfo[]>([]);

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  status: undefined as number | undefined,
  roleCode: '',
});

const dialogVisible = ref(false);
const editingId = ref<number | null>(null);
const formRef = ref<FormInstance>();

const form = reactive({
  username: '',
  password: '',
  realName: '',
  phone: '',
  gender: 0,
  communityId: null as number | null,
  userType: 'DISPATCHER',
  status: 1,
  roleIds: [] as number[],
});

const pageTitle = computed(() => (isAreaAdmin.value ? '调度员管理' : '成员管理'));
const pageDescription = computed(() =>
  isAreaAdmin.value
    ? '管理名下所绑定社区的调度员账号（新建、资料维护及账号启停）'
    : '管理本社区上门服务人员、老年用户及家属账号与角色分配',
);
const createButtonText = computed(() => (isAreaAdmin.value ? '新增调度员' : '新增成员'));
const dialogTitle = computed(() => {
  const roleWord = isAreaAdmin.value ? '调度员' : '社区成员';
  return editingId.value ? `编辑${roleWord}` : `新增${roleWord}`;
});

const selectedRoleId = computed<number | undefined>({
  get: () => form.roleIds[0],
  set: (val: number | undefined) => {
    form.roleIds = val ? [val] : [];
    const matched = assignableRoles.value.find((r) => r.id === val) ?? roleList.value.find((r) => r.id === val);
    if (matched) {
      form.userType = matched.roleCode;
    }
  },
});

const formRules = computed<FormRules>(() => ({
  username: editingId.value
    ? []
    : [
        { required: true, message: '请输入登录账号', trigger: 'blur' },
        { min: 3, max: 50, message: '账号长度需在3到50个字符之间', trigger: 'blur' },
        { pattern: /^[a-zA-Z0-9_.-]+$/, message: '账号仅支持字母、数字及 _ . -', trigger: 'blur' },
      ],
  password: editingId.value
    ? [
        {
          validator: (_rule, value: string, callback) => {
            if (!value) {
              callback();
              return;
            }
            if (!PASSWORD_PATTERN.test(value)) {
              callback(new Error('密码需为8到32位且同时包含字母和数字'));
              return;
            }
            callback();
          },
          trigger: 'blur',
        },
      ]
    : [
        { required: true, message: '请输入初始密码', trigger: 'blur' },
        {
          validator: (_rule, value: string, callback) => {
            if (!PASSWORD_PATTERN.test(value || '')) {
              callback(new Error('密码需为8到32位且同时包含字母和数字'));
              return;
            }
            callback();
          },
          trigger: 'blur',
        },
      ],
  realName: [
    { required: true, message: '请输入用户姓名', trigger: 'blur' },
    { max: 50, message: '姓名长度不能超过50个字符', trigger: 'blur' },
  ],
  phone: [
    {
      pattern: /^$|^1[3-9]\d{9}$/,
      message: '请输入正确的11位手机号或留空',
      trigger: 'blur',
    },
  ],
  communityId: isAreaAdmin.value
    ? [{ required: true, message: '请选择所属社区', trigger: 'change' }]
    : [],
  userType: [{ required: true, message: '请选择账号业务类型', trigger: 'change' }],
  roleIds: [{ type: 'array', required: true, min: 1, max: 1, message: '请选择一个角色', trigger: 'change' }],
}));

function canManageRow(row: UserVO): boolean {
  if (row.id === currentUserId.value || row.username === 'admin') {
    return false;
  }
  if (isAreaAdmin.value) {
    return row.roleCodes.includes('DISPATCHER');
  }
  return (
    row.roleCodes.length > 0 &&
    row.roleCodes.every((code) => ['WORKER', 'ELDER', 'FAMILY'].includes(code)) &&
    row.communityId === (authStore.user?.communityId ?? null)
  );
}

async function loadOptions() {
  try {
    const [rolesRes, commRes] = await Promise.all([listRolesApi(), listCommunitiesApi()]);
    roleList.value = rolesRes.data;
    communityList.value = commRes.data;
  } catch {
    // 统一由拦截器提示
  }
}

async function fetchUsers() {
  loading.value = true;
  try {
    const res = await pageUsersApi({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword.trim() || undefined,
      status: query.status,
      // 区域管理员在「调度员管理」视图仅列 DISPATCHER，避免混列不可维护的角色账号
      roleCode: isAreaAdmin.value ? 'DISPATCHER' : query.roleCode || undefined,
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
  fetchUsers();
}

function handleReset() {
  query.keyword = '';
  query.status = undefined;
  query.roleCode = '';
  query.pageNum = 1;
  fetchUsers();
}

function openCreate() {
  editingId.value = null;
  const defaultRole = assignableRoles.value[0];
  Object.assign(form, {
    username: '',
    password: '',
    realName: '',
    phone: '',
    gender: 0,
    communityId: isAreaAdmin.value
      ? (communityList.value[0]?.id ?? null)
      : (authStore.user?.communityId ?? null),
    userType: defaultRole?.roleCode ?? (isAreaAdmin.value ? 'DISPATCHER' : 'WORKER'),
    status: 1,
    roleIds: defaultRole ? [defaultRole.id] : [],
  });
  dialogVisible.value = true;
}

function openEdit(row: UserVO) {
  editingId.value = row.id;
  const firstRoleId = row.roleIds[0];
  const matched =
    assignableRoles.value.find((r) => r.id === firstRoleId) ??
    roleList.value.find((r) => r.id === firstRoleId);
  Object.assign(form, {
    username: row.username,
    password: '',
    realName: row.realName,
    phone: row.phone ?? '',
    gender: row.gender ?? 0,
    communityId: isAreaAdmin.value ? row.communityId : (authStore.user?.communityId ?? row.communityId),
    userType: matched?.roleCode ?? row.userType,
    status: row.status,
    roleIds: firstRoleId ? [firstRoleId] : [],
  });
  dialogVisible.value = true;
}

async function handleSubmit() {
  if (!formRef.value) return;
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) return;

  submitting.value = true;
  try {
    if (editingId.value) {
      const payload: UserUpdateRequest = {
        realName: form.realName.trim(),
        phone: form.phone.trim() || undefined,
        gender: form.gender,
        communityId: form.communityId,
        userType: form.userType,
        status: form.status,
        roleIds: form.roleIds,
      };
      if (form.password) {
        payload.password = form.password;
      }
      await updateUserApi(editingId.value, payload);
      ElMessage.success('更新用户成功');
    } else {
      const payload: UserCreateRequest = {
        username: form.username.trim(),
        password: form.password,
        realName: form.realName.trim(),
        phone: form.phone.trim() || undefined,
        gender: form.gender,
        communityId: form.communityId,
        userType: form.userType,
        status: form.status,
        roleIds: form.roleIds,
      };
      await createUserApi(payload);
      ElMessage.success('创建用户成功');
    }
    dialogVisible.value = false;
    await fetchUsers();
  } catch {
    // 统一由拦截器提示
  } finally {
    submitting.value = false;
  }
}

async function handleStatusChange(row: UserVO, nextStatus: number) {
  if (nextStatus === 0) {
    try {
      await ElMessageBox.confirm(
        `确认禁用账号「${row.username}」吗？禁用后该账号将无法登录系统。`,
        '禁用账号确认',
        {
          type: 'warning',
          confirmButtonText: '确认禁用',
          cancelButtonText: '取消',
        },
      );
    } catch {
      return;
    }
  }
  try {
    await updateUserStatusApi(row.id, nextStatus);
    row.status = nextStatus;
    ElMessage.success(nextStatus === 1 ? '已启用该账号' : '已禁用该账号');
  } catch {
    await fetchUsers();
  }
}

async function handleDelete(row: UserVO) {
  try {
    await ElMessageBox.confirm(
      `确认删除账号「${row.username}」吗？删除后该账号将无法登录且不可恢复。`,
      '删除账号确认',
      {
        type: 'warning',
        confirmButtonText: '确认删除',
        cancelButtonText: '取消',
      },
    );
    await deleteUserApi(row.id);
    ElMessage.success('删除成功');
    if (tableData.value.length === 1 && query.pageNum > 1) {
      query.pageNum -= 1;
    }
    await fetchUsers();
  } catch {
    // 取消或报错已处理
  }
}

onMounted(async () => {
  await Promise.all([loadOptions(), fetchUsers()]);
});
</script>

<template>
  <PageContainer :title="pageTitle" :description="pageDescription">
    <template #actions>
      <el-button
        v-permission="'system:user:create'"
        type="primary"
        :icon="Plus"
        @click="openCreate"
      >
        {{ createButtonText }}
      </el-button>
    </template>

    <FilterCard>
      <el-input
        v-model="query.keyword"
        placeholder="搜索账号 / 姓名 / 手机号"
        clearable
        style="width: 220px"
        @keyup.enter="handleSearch"
      />
      <el-select
        v-if="!isAreaAdmin"
        v-model="query.roleCode"
        placeholder="全部角色"
        clearable
        style="width: 150px"
      >
        <el-option
          v-for="r in filterRoleOptions"
          :key="r.id"
          :label="r.roleName"
          :value="r.roleCode"
        />
      </el-select>
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px">
        <el-option label="启用" :value="1" />
        <el-option label="禁用" :value="0" />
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
      @update:page-num="fetchUsers"
      @update:page-size="handleSearch"
    >
        <el-table-column prop="username" label="登录账号" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="username-cell">
              <span class="mono-code">{{ row.username }}</span>
              <el-tooltip
                v-if="row.username === 'admin'"
                content="内置区域管理员不可禁用或删除"
                placement="top"
              >
                <span class="builtin-lock">
                  <el-icon><Lock /></el-icon>
                  <span>内置</span>
                </span>
              </el-tooltip>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="realName" label="姓名" min-width="96" show-overflow-tooltip />
        <el-table-column prop="phone" label="联系电话" min-width="126" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="num-tabular">{{ row.phone || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="communityName" label="所属社区" min-width="130" show-overflow-tooltip />
        <el-table-column label="角色" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <el-tag
              v-for="code in row.roleCodes"
              :key="code"
              size="small"
              type="info"
              effect="plain"
              style="margin-right: 4px"
            >
              {{ RoleLabelMap[code] ?? code }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" min-width="105">
          <template #default="{ row }">
            <div class="status-cell">
              <StatusDot
                :label="row.status === 1 ? '启用' : '禁用'"
                :tone="row.status === 1 ? 'success' : 'info'"
              />
              <el-switch
                size="small"
                :model-value="row.status === 1"
                :disabled="!authStore.hasPermission('system:user:update') || !canManageRow(row)"
                @change="(val: string | number | boolean) => handleStatusChange(row, val ? 1 : 0)"
              />
            </div>
          </template>
        </el-table-column>
        <el-table-column label="最近登录时间" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="num-tabular">{{ formatDateTime(row.lastLoginTime) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <el-button
              v-permission="'system:user:update'"
              link
              type="primary"
              :disabled="!canManageRow(row)"
              @click="openEdit(row)"
            >
              编辑
            </el-button>
            <el-button
              v-permission="'system:user:delete'"
              link
              type="danger"
              :disabled="!canManageRow(row)"
              @click="handleDelete(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
    </DataTableCard>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="600px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px">
        <div class="form-section-title">账号信息</div>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="登录账号" prop="username">
              <el-input v-model="form.username" :disabled="Boolean(editingId)" placeholder="3-50位字母或数字" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="editingId ? '重置密码' : '初始密码'" prop="password">
              <el-input
                v-model="form.password"
                type="password"
                show-password
                :placeholder="editingId ? '留空表示不修改密码' : '8-32位且包含字母和数字'"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="用户姓名" prop="realName">
              <el-input v-model="form.realName" placeholder="请输入姓名" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="联系电话" prop="phone">
              <el-input v-model="form.phone" placeholder="选填，11位手机号" />
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section-title">身份与所属社区</div>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="分配角色" prop="roleIds">
              <el-select
                v-model="selectedRoleId"
                placeholder="请选择角色"
                style="width: 100%"
              >
                <el-option
                  v-for="r in assignableRoles"
                  :key="r.id"
                  :label="r.roleName"
                  :value="r.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="所属社区" prop="communityId">
              <el-select
                v-if="isAreaAdmin"
                v-model="form.communityId"
                placeholder="请选择绑定社区"
                style="width: 100%"
              >
                <el-option
                  v-for="c in communityList"
                  :key="c.id"
                  :label="c.communityName"
                  :value="c.id"
                />
              </el-select>
              <el-input
                v-else
                :model-value="authStore.user?.communityName || '本社区'"
                disabled
              />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="业务类型" prop="userType">
              <el-input
                :model-value="RoleLabelMap[form.userType] || form.userType || '由所选角色自动同步'"
                disabled
              />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>
  </PageContainer>
</template>

<style scoped>
.username-cell {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.builtin-lock {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 1px 6px;
  border-radius: 4px;
  background-color: #f1f5f9;
  color: var(--yilin-text-secondary);
  font-size: 11px;
  cursor: help;
}

.status-cell {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
</style>
