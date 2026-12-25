<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Check, Close, Delete, Refresh, Search } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import CommunityFilter from './CommunityFilter.vue';
import FilterCard from '@/components/FilterCard.vue';
import DataTableCard from '@/components/DataTableCard.vue';
import StatusDot from '@/components/StatusDot.vue';
import {
  BindStatusLabelMap,
  BindStatusToneMap,
  FamilyRelationTypeLabelMap,
  formatDateTime,
  RoleCode,
  type CommunityInfo,
  type FamilyRelationVO,
} from '@shared/index';
import {
  pageFamilyBindingsApi,
  reviewFamilyBindingApi,
  unbindFamilyBindingApi,
} from '@/api/familyBinding';
import { listCommunitiesApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';

const authStore = useAuthStore();
const isAreaAdmin = computed(() => authStore.roles.includes(RoleCode.AREA_ADMIN));

const loading = ref(false);
const total = ref(0);
const tableData = ref<FamilyRelationVO[]>([]);
const communityList = ref<CommunityInfo[]>([]);

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  bindStatus: '',
  communityId: undefined as number | undefined,
});

const reviewDialogVisible = ref(false);
const reviewSubmitting = ref(false);
const reviewTarget = ref<FamilyRelationVO | null>(null);
const reviewForm = reactive({
  pass: true,
  reviewRemark: '',
});

function statusTone(status: string) {
  return BindStatusToneMap[status] ?? 'info';
}

async function loadCommunities() {
  if (!isAreaAdmin.value) return;
  const res = await listCommunitiesApi();
  communityList.value = res.data;
}

let latestRequest = 0;
async function fetchBindings() {
  const requestId = ++latestRequest;
  loading.value = true;
  try {
    const res = await pageFamilyBindingsApi({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword.trim() || undefined,
      bindStatus: query.bindStatus || undefined,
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
  fetchBindings();
}

function handleReset() {
  query.keyword = '';
  query.bindStatus = '';
  query.communityId = undefined;
  query.pageNum = 1;
  fetchBindings();
}

function openReviewDialog(row: FamilyRelationVO, pass: boolean) {
  reviewTarget.value = row;
  reviewForm.pass = pass;
  reviewForm.reviewRemark = pass ? '信息核对无误，审核通过' : '';
  reviewDialogVisible.value = true;
}

async function submitReview() {
  if (!reviewTarget.value) return;
  const remark = reviewForm.reviewRemark.trim();
  if (!reviewForm.pass && !remark) {
    ElMessage.warning('驳回申请时必须填写审核备注');
    return;
  }

  reviewSubmitting.value = true;
  try {
    await reviewFamilyBindingApi(reviewTarget.value.id, {
      pass: reviewForm.pass,
      reviewRemark: remark || undefined,
    });
    ElMessage.success(reviewForm.pass ? '已审核通过' : '已驳回申请');
    reviewDialogVisible.value = false;
    await fetchBindings();
  } catch {
    // 统一由拦截器提示
  } finally {
    reviewSubmitting.value = false;
  }
}

async function handleUnbind(row: FamilyRelationVO) {
  try {
    await ElMessageBox.confirm(
      `确定解除「${row.communityName}」家属「${row.familyName}」与老人「${row.elderName}」的绑定关系吗？解除后家属将无法继续代约该老人服务。`,
      '解除绑定确认',
      {
        confirmButtonText: '确定解除',
        cancelButtonText: '取消',
        type: 'warning',
      }
    );
    await unbindFamilyBindingApi(row.id);
    ElMessage.success('已解除绑定关系');
    await fetchBindings();
  } catch {
    // 取消操作
  }
}

onMounted(async () => {
  await Promise.all([loadCommunities(), fetchBindings()]);
});
</script>

<template>
  <PageContainer title="家属绑定审核">
    <FilterCard>
      <CommunityFilter
        :model-value="query.communityId"
        :communities="communityList"
        @update:model-value="query.communityId = $event; handleSearch()"
      />
      <el-input
        v-model="query.keyword"
        placeholder="搜索老人姓名/档案号或家属姓名/电话"
        clearable
        style="width: 260px"
        @keyup.enter="handleSearch"
      >
        <template #prefix>
          <el-icon><Search /></el-icon>
        </template>
      </el-input>

      <el-select
        v-model="query.bindStatus"
        placeholder="审核状态"
        clearable
        style="width: 140px"
        @change="handleSearch"
      >
        <el-option
          v-for="(label, code) in BindStatusLabelMap"
          :key="code"
          :label="label"
          :value="code"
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
      @update:page-num="fetchBindings"
      @update:page-size="handleSearch"
    >
        <el-table-column prop="communityName" label="所属社区" min-width="130" show-overflow-tooltip />
        <el-table-column label="老人信息" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="bold-text">{{ row.elderName }}</div>
            <div class="sub-text mono-code">{{ row.elderCode }}</div>
          </template>
        </el-table-column>


        <el-table-column label="申请家属" min-width="145" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="bold-text">{{ row.familyName }}</div>
            <div class="sub-text num-tabular">{{ row.familyPhone || '-' }}</div>
          </template>
        </el-table-column>

        <el-table-column label="亲属关系" width="100" align="center">
          <template #default="{ row }">
            {{ FamilyRelationTypeLabelMap[row.relationType] ?? row.relationType }}
          </template>
        </el-table-column>

        <el-table-column label="第一联系人" width="100" align="center">
          <template #default="{ row }">
            <span v-if="row.isPrimary === 1" class="bold-text">是</span>
            <span v-else class="sub-text">否</span>
          </template>
        </el-table-column>

        <el-table-column label="审核状态" min-width="100">
          <template #default="{ row }">
            <StatusDot
              :label="BindStatusLabelMap[row.bindStatus] ?? row.bindStatus"
              :tone="statusTone(row.bindStatus)"
            />
          </template>
        </el-table-column>

        <el-table-column label="审核信息" min-width="175" show-overflow-tooltip>
          <template #default="{ row }">
            <template v-if="row.reviewerName || row.reviewRemark">
              <div>{{ row.reviewRemark || '-' }}</div>
              <div v-if="row.reviewerName" class="sub-text">审核人：{{ row.reviewerName }}</div>
            </template>
            <span v-else class="sub-text">待社区调度员核验</span>
          </template>
        </el-table-column>

        <el-table-column label="申请时间" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="num-tabular">{{ formatDateTime(row.createTime) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <template v-if="row.bindStatus === 'PENDING'">
              <el-button
                link
                type="primary"
                :icon="Check"
                @click="openReviewDialog(row, true)"
              >
                通过
              </el-button>
              <el-button
                link
                type="primary"
                :icon="Close"
                @click="openReviewDialog(row, false)"
              >
                驳回
              </el-button>
            </template>
            <el-button
              v-else-if="row.bindStatus === 'APPROVED'"
              link
              type="danger"
              :icon="Delete"
              @click="handleUnbind(row)"
            >
              解除绑定
            </el-button>
            <span v-else class="sub-text">—</span>
          </template>
        </el-table-column>
    </DataTableCard>

    <el-dialog
      v-model="reviewDialogVisible"
      :title="reviewForm.pass ? '审核通过确认' : '驳回绑定申请'"
      width="460px"
      destroy-on-close
    >
      <div v-if="reviewTarget" class="dialog-summary">
        <div>所属社区：<strong>{{ reviewTarget.communityName }}</strong></div>
        <div>
          家属 <strong>{{ reviewTarget.familyName }}</strong>（{{
            FamilyRelationTypeLabelMap[reviewTarget.relationType] ?? reviewTarget.relationType
          }}）申请绑定老人 <strong>{{ reviewTarget.elderName }}</strong>（{{
            reviewTarget.elderCode
          }}）
        </div>
        <div v-if="reviewForm.pass && reviewTarget.isPrimary === 1" class="primary-tip">
          该申请勾选了“第一联系人”，审核通过后将自动替换该老人原第一联系人设置。
        </div>
      </div>

      <el-form label-width="82px" style="margin-top: 14px">
        <el-form-item :label="reviewForm.pass ? '审核备注' : '驳回原因'" :required="!reviewForm.pass">
          <el-input
            v-model="reviewForm.reviewRemark"
            type="textarea"
            :rows="3"
            maxlength="255"
            show-word-limit
            :placeholder="reviewForm.pass ? '可填写核验说明（选填）' : '请填写驳回原因（必填）'"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="reviewDialogVisible = false">取消</el-button>
        <el-button
          :type="reviewForm.pass ? 'primary' : 'danger'"
          :loading="reviewSubmitting"
          @click="submitReview"
        >
          {{ reviewForm.pass ? '确认通过' : '确认驳回' }}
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

.dialog-summary {
  padding: var(--yilin-space-3) var(--yilin-space-4);
  border-radius: var(--yilin-radius-sm);
  background-color: #f8fafc;
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
  line-height: 1.6;
}

.primary-tip {
  margin-top: var(--yilin-space-2);
  color: #b45309;
  font-size: var(--yilin-font-xs);
}
</style>
