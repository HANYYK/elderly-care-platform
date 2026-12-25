<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus';
import { Plus, Refresh, Search } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import FilterCard from '@/components/FilterCard.vue';
import DataTableCard from '@/components/DataTableCard.vue';
import StatusDot from '@/components/StatusDot.vue';
import {
  RoleCode,
  ServiceCategoryLabelMap,
  type CommunityInfo,
  type ServiceItemCreateRequest,
  type ServiceItemUpdateRequest,
  type ServiceItemVO,
  type SkillOptionVO,
} from '@shared/index';
import {
  createServiceItemApi,
  deleteServiceItemApi,
  listServiceSkillOptionsApi,
  pageServiceItemsApi,
  updateServiceItemApi,
  updateServiceItemStatusApi,
} from '@/api/serviceItem';
import { listCommunitiesApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';

const authStore = useAuthStore();
const isAreaAdmin = computed(() => authStore.roles.includes(RoleCode.AREA_ADMIN));
const isBuiltinAdmin = computed(
  () => isAreaAdmin.value && authStore.user?.username === 'admin',
);

const loading = ref(false);
const submitting = ref(false);
const total = ref(0);
const tableData = ref<ServiceItemVO[]>([]);
const communityList = ref<CommunityInfo[]>([]);
const skillList = ref<SkillOptionVO[]>([]);

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  category: '',
  status: undefined as number | undefined,
});

const dialogVisible = ref(false);
const editingId = ref<number | null>(null);
const formRef = ref<FormInstance>();

const form = reactive({
  itemCode: '',
  communityId: null as number | null,
  itemName: '',
  category: 'MEAL',
  minimumLevel: 'JUNIOR',
  requiredSkillCode: '' as string,
  durationMinutes: 60,
  price: 50,
  subsidyEligible: 1,
  description: '',
  status: 1,
});

const dialogTitle = computed(() => (editingId.value ? '编辑服务项目' : '新增服务项目'));

const formRules = computed<FormRules>(() => ({
  communityId:
    isAreaAdmin.value && !isBuiltinAdmin.value
      ? [{ required: true, message: '请选择所属社区', trigger: 'change' }]
      : [],
  itemName: [{ required: true, message: '请输入服务项目名称', trigger: 'blur' }],
  category: [{ required: true, message: '请选择服务分类', trigger: 'change' }],
  durationMinutes: [
    { required: true, message: '请输入标准时长', trigger: 'blur' },
    { type: 'number', min: 15, max: 240, message: '时长需在 15 至 240 分钟之间', trigger: 'blur' },
  ],
  price: [
    { required: true, message: '请输入参考收费标准', trigger: 'blur' },
    { type: 'number', min: 0, message: '参考收费标准不能小于 0', trigger: 'blur' },
  ],
}));

function canWriteRow(row: ServiceItemVO): boolean {
  if (!authStore.hasPermission('service:item:write')) return false;
  if (row.communityId === null) {
    // 全平台通用服务项目仅内置 admin 可维护
    return isBuiltinAdmin.value;
  }
  if (isAreaAdmin.value) return true;
  // DISPATCHER 不能维护他社区项目
  return row.communityId === authStore.user?.communityId;
}

async function loadOptions() {
  const [commRes, skillRes] = await Promise.all([
    listCommunitiesApi(),
    listServiceSkillOptionsApi(),
  ]);
  communityList.value = commRes.data;
  skillList.value = skillRes.data;
}

async function fetchItems() {
  loading.value = true;
  try {
    const res = await pageServiceItemsApi({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword.trim() || undefined,
      category: query.category || undefined,
      status: query.status,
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
  fetchItems();
}

function handleReset() {
  query.keyword = '';
  query.category = '';
  query.status = undefined;
  query.pageNum = 1;
  fetchItems();
}

function openCreate() {
  editingId.value = null;
  Object.assign(form, {
    itemCode: '',
    communityId: isBuiltinAdmin.value
      ? null
      : isAreaAdmin.value
        ? (communityList.value[0]?.id ?? null)
        : (authStore.user?.communityId ?? null),
    itemName: '',
    category: 'MEAL',
    minimumLevel: 'JUNIOR',
    requiredSkillCode: '',
    durationMinutes: 60,
    price: 50,
    subsidyEligible: 1,
    description: '',
    status: 1,
  });
  dialogVisible.value = true;
}

function openEdit(row: ServiceItemVO) {
  editingId.value = row.id;
  Object.assign(form, {
    itemCode: row.itemCode,
    communityId: row.communityId,
    itemName: row.itemName,
    category: row.category,
    minimumLevel: row.minimumLevel ?? 'JUNIOR',
    requiredSkillCode: row.requiredSkillCode ?? '',
    durationMinutes: row.durationMinutes,
    price: Number(row.price),
    subsidyEligible: row.subsidyEligible,
    description: row.description ?? '',
    status: row.status,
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
      const payload: ServiceItemUpdateRequest = {
        communityId: isAreaAdmin.value ? form.communityId : authStore.user?.communityId ?? null,
        itemName: form.itemName.trim(),
        category: form.category,
        minimumLevel: form.minimumLevel,
        requiredSkillCode: form.requiredSkillCode || null,
        durationMinutes: form.durationMinutes,
        price: form.price,
        subsidyEligible: form.subsidyEligible,
        description: form.description.trim() || undefined,
        status: form.status,
      };
      await updateServiceItemApi(editingId.value, payload);
      ElMessage.success('更新服务项目成功');
    } else {
      const payload: ServiceItemCreateRequest = {
        communityId: isAreaAdmin.value ? form.communityId : authStore.user?.communityId ?? null,
        itemName: form.itemName.trim(),
        category: form.category,
        minimumLevel: form.minimumLevel,
        requiredSkillCode: form.requiredSkillCode || null,
        durationMinutes: form.durationMinutes,
        price: form.price,
        subsidyEligible: form.subsidyEligible,
        description: form.description.trim() || undefined,
        status: form.status,
      };
      await createServiceItemApi(payload);
      ElMessage.success('新增服务项目成功');
    }
    dialogVisible.value = false;
    await fetchItems();
  } catch {
    // 统一由拦截器提示
  } finally {
    submitting.value = false;
  }
}

async function handleStatusChange(row: ServiceItemVO, nextStatus: number) {
  try {
    const res = await updateServiceItemStatusApi(row.id, nextStatus);
    row.status = nextStatus;
    if (res.data.warning) {
      ElMessage.warning(res.data.warning);
    } else {
      ElMessage.success(nextStatus === 1 ? '服务项目已上架' : '服务项目已下架');
    }
  } catch {
    await fetchItems();
  }
}

async function handleDelete(row: ServiceItemVO) {
  try {
    await ElMessageBox.confirm(`确认删除服务项目「${row.itemName}」吗？`, '删除确认', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
    });
    await deleteServiceItemApi(row.id);
    ElMessage.success('删除成功');
    if (tableData.value.length === 1 && query.pageNum > 1) {
      query.pageNum -= 1;
    }
    await fetchItems();
  } catch {
    // 取消或报错已处理
  }
}

onMounted(async () => {
  await Promise.all([loadOptions(), fetchItems()]);
});
</script>

<template>
  <PageContainer title="服务项目">
    <template #actions>
      <el-button
        v-permission="'service:item:write'"
        type="primary"
        :icon="Plus"
        @click="openCreate"
      >
        新增服务项目
      </el-button>
    </template>

    <FilterCard>
      <el-input
        v-model="query.keyword"
        placeholder="搜索项目名称 / 编码 / 说明"
        clearable
        style="width: 220px"
        @keyup.enter="handleSearch"
      />
      <el-select v-model="query.category" placeholder="全部分类" clearable style="width: 140px">
        <el-option
          v-for="(label, code) in ServiceCategoryLabelMap"
          :key="code"
          :label="label"
          :value="code"
        />
      </el-select>
      <el-select v-model="query.status" placeholder="上下架状态" clearable style="width: 130px">
        <el-option label="已上架" :value="1" />
        <el-option label="已下架" :value="0" />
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
      @update:page-num="fetchItems"
      @update:page-size="handleSearch"
    >
        <el-table-column prop="itemCode" label="编码" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono-code">{{ row.itemCode }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="itemName" label="项目名称" min-width="150" show-overflow-tooltip />
        <el-table-column label="服务分类" min-width="100" show-overflow-tooltip>
          <template #default="{ row }">
            {{ ServiceCategoryLabelMap[row.category] ?? row.category }}
          </template>
        </el-table-column>
        <el-table-column label="所需技能" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.skillName || '无需特定资质' }}</template>
        </el-table-column>
        <el-table-column label="时长" width="84" align="center">
          <template #default="{ row }">
            <span class="num-tabular">{{ row.durationMinutes }}分</span>
          </template>
        </el-table-column>
        <el-table-column label="参考价格" width="100" align="right">
          <template #default="{ row }">
            <span class="num-tabular">¥{{ Number(row.price).toFixed(2) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="助老补贴" min-width="100">
          <template #default="{ row }">
            <StatusDot
              :label="row.subsidyEligible === 1 ? '支持' : '不支持'"
              :tone="row.subsidyEligible === 1 ? 'success' : 'info'"
            />
          </template>
        </el-table-column>
        <el-table-column prop="communityName" label="适用社区" min-width="125" show-overflow-tooltip />
        <el-table-column label="上架状态" min-width="100" align="center">
          <template #default="{ row }">
            <el-switch
              :model-value="row.status === 1"
              :disabled="!canWriteRow(row)"
              @change="(val: string | number | boolean) => handleStatusChange(row, val ? 1 : 0)"
            />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <el-button
              v-permission="'service:item:write'"
              link
              type="primary"
              :disabled="!canWriteRow(row)"
              @click="openEdit(row)"
            >
              编辑
            </el-button>
            <el-button
              v-permission="'service:item:write'"
              link
              type="danger"
              :disabled="!canWriteRow(row)"
              @click="handleDelete(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
    </DataTableCard>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="600px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px">
        <div class="form-section-title">基础信息</div>
        <el-row :gutter="16">
          <el-col v-if="editingId" :span="12">
            <el-form-item label="项目编码">
              <el-input :model-value="form.itemCode" disabled />
            </el-form-item>
          </el-col>
          <el-col :span="editingId ? 12 : 24">
            <el-form-item label="适用社区" prop="communityId">
              <el-select
                v-if="isAreaAdmin"
                v-model="form.communityId"
                :clearable="isBuiltinAdmin"
                :placeholder="isBuiltinAdmin ? '留空表示全平台通用项目' : '请选择所属社区'"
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
          <el-col :span="24">
            <el-form-item label="项目名称" prop="itemName">
              <el-input v-model="form.itemName" placeholder="请输入服务项目名称" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="服务分类" prop="category">
              <el-select v-model="form.category" style="width: 100%">
                <el-option
                  v-for="(label, code) in ServiceCategoryLabelMap"
                  :key="code"
                  :label="label"
                  :value="code"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="最低技能等级">
              <el-select v-model="form.minimumLevel" :disabled="!form.requiredSkillCode">
                <el-option v-for="(name,key) in {JUNIOR:'初级',STANDARD:'标准',SENIOR:'高级',EXPERT:'资深专家'}" :key="key" :label="name" :value="key"/>
              </el-select>
            </el-form-item>
            <el-form-item label="所需技能">
              <el-select
                v-model="form.requiredSkillCode"
                clearable
                placeholder="无特定要求可留空"
                style="width: 100%"
              >
                <el-option
                  v-for="sk in skillList"
                  :key="sk.skillCode"
                  :label="sk.skillName"
                  :value="sk.skillCode"
                />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section-title">收费与上架配置</div>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="标准时长" prop="durationMinutes">
              <el-input-number v-model="form.durationMinutes" :min="15" :max="240" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="参考价格" prop="price">
              <el-input-number
                v-model="form.price"
                :min="0"
                :precision="2"
                :step="5"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="助老补贴">
              <el-radio-group v-model="form.subsidyEligible">
                <el-radio :value="1">支持</el-radio>
                <el-radio :value="0">不支持</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="上架状态">
              <el-radio-group v-model="form.status">
                <el-radio :value="1">上架</el-radio>
                <el-radio :value="0">下架</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="服务说明">
              <el-input
                v-model="form.description"
                type="textarea"
                :rows="3"
                maxlength="500"
                show-word-limit
                placeholder="请输入服务内容及注意事项"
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
