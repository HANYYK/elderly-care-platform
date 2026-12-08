<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus';
import { Plus, Refresh, Search } from '@element-plus/icons-vue';
import {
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
  userType: 'STAFF',
  status: 1,
  roleIds: [] as number[],
});

const dialogTitle = computed(() => (editingId.value ? '编辑用户' : '新增用户'));

const formRules = computed<FormRules>(() => ({
  username: editingId.value
    ? []
    : [
        { required: true, message: '请输入登录账号', trigger: 'blur' },
        { min: 3, max: 50, message: '账号长度需在3到50个字符之间', trigger: 'blur' },
      ],
  password: editingId.value
    ? [
        {
          validator: (_rule, value: string, callback) => {
            if (!value) {
              callback();
              return;
            }
            if (value.length < 6 || value.length > 32) {
              callback(new Error('密码长度需在6到32个字符之间'));
              return;
            }
            callback();
          },
          trigger: 'blur',
        },
      ]
    : [
        { required: true, message: '请输入初始密码', trigger: 'blur' },
        { min: 6, max: 32, message: '密码长度需在6到32个字符之间', trigger: 'blur' },
      ],
  realName: [{ required: true, message: '请输入用户姓名', trigger: 'blur' }],
  phone: [
    {
      pattern: /^$|^1[3-9]\d{9}$/,
      message: '请输入正确的11位手机号或留空',
      trigger: 'blur',
    },
  ],
  userType: [{ required: true, message: '请选择账号业务类型', trigger: 'change' }],
  roleIds: [{ type: 'array', required: true, min: 1, message: '请至少选择一个角色', trigger: 'change' }],
}));

async function loadOptions() {
  const [rolesRes, commRes] = await Promise.all([listRolesApi(), listCommunitiesApi()]);
  roleList.value = rolesRes.data;
  communityList.value = commRes.data;
}

async function fetchUsers() {
  loading.value = true;
  try {
    const res = await pageUsersApi({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword.trim() || undefined,
      status: query.status,
      roleCode: query.roleCode || undefined,
    });
    tableData.value = res.data.records;
    total.value = res.data.total;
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
  Object.assign(form, {
    username: '',
    password: '',
    realName: '',
    phone: '',
    gender: 0,
    communityId: communityList.value[0]?.id ?? null,
    userType: 'STAFF',
    status: 1,
    roleIds: [],
  });
  dialogVisible.value = true;
}

function openEdit(row: UserVO) {
  editingId.value = row.id;
  Object.assign(form, {
    username: row.username,
    password: '',
    realName: row.realName,
    phone: row.phone ?? '',
    gender: row.gender ?? 0,
    communityId: row.communityId,
    userType: row.userType,
    status: row.status,
    roleIds: [...row.roleIds],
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
  } finally {
    submitting.value = false;
  }
}

async function handleStatusChange(row: UserVO, nextStatus: number) {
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
    await ElMessageBox.confirm(`确认删除账号「${row.username}」吗？`, '删除确认', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
    });
    await deleteUserApi(row.id);
    ElMessage.success('删除成功');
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
  <div class="page-wrap">
    <section class="toolbar-card yilin-card">
      <div class="filter-row">
        <el-input
          v-model="query.keyword"
          placeholder="搜索账号 / 姓名 / 手机号"
          clearable
          style="width: 220px"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="query.roleCode" placeholder="全部角色" clearable style="width: 150px">
          <el-option
            v-for="r in roleList"
            :key="r.id"
            :label="r.roleName"
            :value="r.roleCode"
          />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px">
          <el-option label="启用" :value="1" />
          <el-option label="禁用" :value="0" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>

      <el-button
        v-permission="'system:user:create'"
        type="primary"
        :icon="Plus"
        @click="openCreate"
      >
        新增用户
      </el-button>
    </section>

    <section class="table-card yilin-card">
      <el-table v-loading="loading" :data="tableData" stripe style="width: 100%">
        <el-table-column prop="username" label="登录账号" min-width="96" />
        <el-table-column prop="realName" label="姓名" min-width="88" />
        <el-table-column prop="phone" label="联系电话" min-width="116">
          <template #default="{ row }">{{ row.phone || '-' }}</template>
        </el-table-column>
        <el-table-column prop="communityName" label="所属社区" min-width="120" show-overflow-tooltip />
        <el-table-column label="角色" min-width="118">
          <template #default="{ row }">
            <el-tag
              v-for="code in row.roleCodes"
              :key="code"
              size="small"
              effect="plain"
              style="margin-right: 4px"
            >
              {{ RoleLabelMap[code] ?? code }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="76" align="center">
          <template #default="{ row }">
            <el-switch
              :model-value="row.status === 1"
              :disabled="
                !authStore.hasPermission('system:user:update') ||
                row.username === 'admin' ||
                row.id === authStore.user?.id
              "
              @change="(val: string | number | boolean) => handleStatusChange(row, val ? 1 : 0)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="lastLoginTime" label="最近登录时间" width="155">
          <template #default="{ row }">{{ row.lastLoginTime || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="115">
          <template #default="{ row }">
            <el-button
              v-permission="'system:user:update'"
              link
              type="primary"
              @click="openEdit(row)"
            >
              编辑
            </el-button>
            <el-button
              v-permission="'system:user:delete'"
              link
              type="danger"
              :disabled="row.username === 'admin' || row.id === authStore.user?.id"
              @click="handleDelete(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @current-change="fetchUsers"
          @size-change="handleSearch"
        />
      </div>
    </section>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="520px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="92px">
        <el-form-item label="登录账号" prop="username">
          <el-input v-model="form.username" :disabled="Boolean(editingId)" placeholder="3-50位字母或数字" />
        </el-form-item>
        <el-form-item :label="editingId ? '重置密码' : '初始密码'" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            :placeholder="editingId ? '留空表示不修改密码' : '至少6位密码'"
          />
        </el-form-item>
        <el-form-item label="用户姓名" prop="realName">
          <el-input v-model="form.realName" placeholder="请输入姓名" />
        </el-form-item>
        <el-form-item label="联系电话" prop="phone">
          <el-input v-model="form.phone" placeholder="选填，11位手机号" />
        </el-form-item>
        <el-form-item label="业务类型" prop="userType">
          <el-select v-model="form.userType" style="width: 100%">
            <el-option label="系统管理员" value="ADMIN" />
            <el-option label="社区工作人员" value="STAFF" />
            <el-option label="老年用户" value="ELDER" />
            <el-option label="家属用户" value="FAMILY" />
          </el-select>
        </el-form-item>
        <el-form-item label="所属社区">
          <el-select v-model="form.communityId" clearable placeholder="全平台可留空" style="width: 100%">
            <el-option
              v-for="c in communityList"
              :key="c.id"
              :label="c.communityName"
              :value="c.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="分配角色" prop="roleIds">
          <el-select v-model="form.roleIds" multiple placeholder="请选择角色" style="width: 100%">
            <el-option
              v-for="r in roleList"
              :key="r.id"
              :label="r.roleName"
              :value="r.id"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">保存</el-button>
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
</style>
