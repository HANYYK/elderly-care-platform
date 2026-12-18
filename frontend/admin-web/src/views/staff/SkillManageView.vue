<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus';
import { Plus, Refresh, Search } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import FilterCard from '@/components/FilterCard.vue';
import DataTableCard from '@/components/DataTableCard.vue';
import StatusDot from '@/components/StatusDot.vue';
import { formatDateTime, RoleCode, type ServiceSkillVO } from '@shared/index';
import { useAuthStore } from '@/stores/auth';
import {
  createServiceSkillApi,
  deleteServiceSkillApi,
  listServiceSkillsApi,
  updateServiceSkillApi,
} from '@/api/staff';

const authStore = useAuthStore();
const isAreaAdmin = computed(() => authStore.roles.includes(RoleCode.AREA_ADMIN));
// 全局技能字典仅平台内置 admin 可维护，其余区域管理员只读查看
const isBuiltinAdmin = computed(
  () => isAreaAdmin.value && authStore.user?.username === 'admin',
);
const loading = ref(false);
const submitting = ref(false);
const keyword = ref('');
const tableData = ref<ServiceSkillVO[]>([]);

const dialogVisible = ref(false);
const editingId = ref<number | null>(null);
const formRef = ref<FormInstance>();

const form = reactive({
  skillCode: '',
  skillName: '',
  description: '',
  status: 1,
});

const dialogTitle = computed(() => (editingId.value ? '编辑技能标签' : '新增技能标签'));

const formRules: FormRules = {
  skillCode: [
    { required: true, message: '请输入技能编码', trigger: 'blur' },
    {
      pattern: /^[A-Za-z0-9_]{2,32}$/,
      message: '技能编码仅支持2-32位字母、数字或下划线',
      trigger: 'blur',
    },
  ],
  skillName: [{ required: true, message: '请输入技能名称', trigger: 'blur' }],
};

async function fetchSkills() {
  loading.value = true;
  try {
    const res = await listServiceSkillsApi({
      includeDisabled: true,
      keyword: keyword.value.trim() || undefined,
    });
    tableData.value = res.data;
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
  }
}

function handleReset() {
  keyword.value = '';
  fetchSkills();
}

function openCreateDialog() {
  editingId.value = null;
  Object.assign(form, {
    skillCode: '',
    skillName: '',
    description: '',
    status: 1,
  });
  dialogVisible.value = true;
}

function openEditDialog(row: ServiceSkillVO) {
  editingId.value = row.id;
  Object.assign(form, {
    skillCode: row.skillCode,
    skillName: row.skillName,
    description: row.description ?? '',
    status: row.status,
  });
  dialogVisible.value = true;
}

async function handleSubmit() {
  const valid = await formRef.value?.validate().catch(() => false);
  if (!valid) return;

  submitting.value = true;
  try {
    if (editingId.value) {
      await updateServiceSkillApi(editingId.value, {
        skillCode: form.skillCode.trim().toUpperCase(),
        skillName: form.skillName.trim(),
        description: form.description.trim() || undefined,
        status: form.status,
      });
      ElMessage.success('技能标签已更新');
    } else {
      await createServiceSkillApi({
        skillCode: form.skillCode.trim().toUpperCase(),
        skillName: form.skillName.trim(),
        description: form.description.trim() || undefined,
        status: form.status,
      });
      ElMessage.success('新增技能标签成功');
    }
    dialogVisible.value = false;
    await fetchSkills();
  } catch {
    // 统一由 http 拦截器提示
  } finally {
    submitting.value = false;
  }
}

async function handleDelete(row: ServiceSkillVO) {
  try {
    await ElMessageBox.confirm(
      `确定删除技能标签「${row.skillName} (${row.skillCode})」吗？若已被服务项目或服务人员引用将拒绝删除。`,
      '删除确认',
      {
        confirmButtonText: '确定删除',
        cancelButtonText: '取消',
        type: 'warning',
      },
    );
    await deleteServiceSkillApi(row.id);
    ElMessage.success('技能标签已删除');
    await fetchSkills();
  } catch {
    // 取消或服务端返回 409 时已由全局拦截器提示
  }
}

onMounted(fetchSkills);
</script>

<template>
  <PageContainer title="技能字典" description="维护服务项目与服务人员共用的技能标签及资质要求">
    <template #actions>
      <el-button
        v-if="isBuiltinAdmin"
        type="primary"
        :icon="Plus"
        @click="openCreateDialog"
      >
        新增技能
      </el-button>
    </template>

    <FilterCard>
      <el-input
        v-model="keyword"
        placeholder="搜索技能编码、名称或描述"
        clearable
        style="width: 240px"
        @keyup.enter="fetchSkills"
      >
        <template #prefix>
          <el-icon><Search /></el-icon>
        </template>
      </el-input>

      <template #actions>
        <el-button type="primary" :icon="Search" @click="fetchSkills">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </template>
    </FilterCard>

    <DataTableCard :data="tableData" :loading="loading" :show-pagination="false">
        <el-table-column prop="skillCode" label="技能编码" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono-code">{{ row.skillCode }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="skillName" label="技能名称" min-width="160" show-overflow-tooltip />
        <el-table-column prop="description" label="技能描述与资质要求" min-width="260" show-overflow-tooltip />
        <el-table-column label="状态" min-width="100">
          <template #default="{ row }">
            <StatusDot
              :label="row.status === 1 ? '启用' : '停用'"
              :tone="row.status === 1 ? 'success' : 'info'"
            />
          </template>
        </el-table-column>
        <el-table-column label="更新时间" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="num-tabular">{{ formatDateTime(row.updateTime) }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="isBuiltinAdmin" label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              @click="openEditDialog(row)"
            >
              编辑
            </el-button>
            <el-button
              link
              type="danger"
              @click="handleDelete(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
    </DataTableCard>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="500px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px">
        <el-form-item label="技能编码" prop="skillCode">
          <el-input
            v-model="form.skillCode"
            maxlength="32"
            placeholder="如：SKILL_DEMENTIA（自动转大写）"
          />
        </el-form-item>

        <el-form-item label="技能名称" prop="skillName">
          <el-input v-model="form.skillName" maxlength="64" placeholder="请输入技能名称" />
        </el-form-item>

        <el-form-item label="启用状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="资质与描述">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="3"
            maxlength="255"
            show-word-limit
            placeholder="请输入技能说明与上岗资质要求"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>
  </PageContainer>
</template>
