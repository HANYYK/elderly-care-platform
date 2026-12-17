<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { DataAnalysis, OfficeBuilding, Plus, Refresh } from '@element-plus/icons-vue';
import type { CommunityCreateRequest, CommunityInfo } from '@shared/index';
import { createCommunityApi, listCommunitiesApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';
import PageContainer from '@/components/PageContainer.vue';
import StatusDot from '@/components/StatusDot.vue';

const router = useRouter();
const authStore = useAuthStore();

const loading = ref(false);
const submitting = ref(false);
const communities = ref<CommunityInfo[]>([]);
const dialogVisible = ref(false);
const formRef = ref<FormInstance>();

const form = reactive<CommunityCreateRequest>({
  communityName: '',
  province: '',
  city: '',
  district: '',
  address: '',
  contactName: '',
  contactPhone: '',
  remark: '',
});

const rules: FormRules = {
  communityName: [
    { required: true, message: '请输入社区名称', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        const trimmed = (value || '').trim();
        if (trimmed.length < 2 || trimmed.length > 50) {
          callback(new Error('社区名称长度需在2到50个字符之间'));
          return;
        }
        callback();
      },
      trigger: 'blur',
    },
  ],
  contactPhone: [
    {
      pattern: /^$|^1[3-9]\d{9}$/,
      message: '请输入正确的11位手机号或留空',
      trigger: 'blur',
    },
  ],
};

async function loadCommunities() {
  loading.value = true;
  try {
    const res = await listCommunitiesApi();
    communities.value = res.data;
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
  }
}

function openCreateDialog() {
  Object.assign(form, {
    communityName: '',
    province: '',
    city: '',
    district: '',
    address: '',
    contactName: '',
    contactPhone: '',
    remark: '',
  });
  dialogVisible.value = true;
}

async function handleCreate() {
  if (!formRef.value) return;
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) return;

  submitting.value = true;
  try {
    await createCommunityApi({
      communityName: form.communityName.trim(),
      province: form.province?.trim() || undefined,
      city: form.city?.trim() || undefined,
      district: form.district?.trim() || undefined,
      address: form.address?.trim() || undefined,
      contactName: form.contactName?.trim() || undefined,
      contactPhone: form.contactPhone?.trim() || undefined,
      remark: form.remark?.trim() || undefined,
    });
    ElMessage.success('新建社区成功，已自动绑定至您的管理范围');
    dialogVisible.value = false;
    // 同步刷新 /auth/me，确保顶栏绑定社区计数与全站上下文即时更新
    await Promise.all([loadCommunities(), authStore.fetchCurrentUser()]);
  } catch {
    // 统一由拦截器提示
  } finally {
    submitting.value = false;
  }
}

function formatLocation(item: CommunityInfo): string {
  const region = [item.province, item.city, item.district].filter(Boolean).join('');
  const full = [region, item.address].filter(Boolean).join(' ');
  return full || '暂未填写地址';
}

function enterDashboard(communityId: number) {
  router.push({ path: '/dashboard', query: { communityId: String(communityId) } });
}

onMounted(() => {
  loadCommunities();
});
</script>

<template>
  <PageContainer
    title="我的社区"
    description="查看名下已绑定的社区列表，支持自主新建社区并自动纳入区域管辖范围"
  >
    <template #actions>
      <el-button :icon="Refresh" :loading="loading" @click="loadCommunities">刷新列表</el-button>
      <el-button type="primary" :icon="Plus" @click="openCreateDialog">新建社区</el-button>
    </template>

    <div v-loading="loading" class="panel-card yilin-card">
      <div class="panel-head">
        <div class="panel-head-left">
          <el-icon class="panel-icon"><OfficeBuilding /></el-icon>
          <div>
            <h2 class="panel-title">已绑定社区（{{ communities.length }} 个）</h2>
            <p class="panel-sub">新建后的社区将自动绑定到当前区域管理员账号名下，可立即前往配置调度员或查看运营看板</p>
          </div>
        </div>
      </div>

      <el-table
        v-if="communities.length > 0"
        :data="communities"
        stripe
        style="width: 100%"
      >
        <el-table-column prop="communityCode" label="社区编码" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono-code">{{ row.communityCode }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="communityName" label="社区名称" min-width="170" show-overflow-tooltip />
        <el-table-column label="所在地与地址" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <span>{{ formatLocation(row) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="contactName" label="负责人" min-width="100" show-overflow-tooltip>
          <template #default="{ row }">
            <span>{{ row.contactName || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="contactPhone" label="联系电话" min-width="130" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="num-tabular">{{ row.contactPhone || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <StatusDot
              :label="row.status === 1 ? '启用中' : '已停用'"
              :tone="row.status === 1 ? 'success' : 'info'"
            />
          </template>
        </el-table-column>
        <el-table-column label="运营入口" width="120" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :icon="DataAnalysis" @click="enterDashboard(row.id)">
              进入看板
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div v-else-if="!loading" class="empty-wrap">
        <el-empty description="尚未绑定任何社区，请先创建您的第一个服务社区" :image-size="84">
          <el-button type="primary" :icon="Plus" @click="openCreateDialog">立即新建社区</el-button>
        </el-empty>
      </div>
    </div>

    <el-dialog v-model="dialogVisible" title="新建社区" width="560px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item label="社区名称" prop="communityName">
          <el-input
            v-model="form.communityName"
            placeholder="请输入2-50字社区名称，如：颐邻·滨江新苑"
            maxlength="50"
            show-word-limit
          />
        </el-form-item>
        <el-row :gutter="14">
          <el-col :span="8">
            <el-form-item label="省份">
              <el-input v-model="form.province" placeholder="如：上海市" maxlength="50" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="城市">
              <el-input v-model="form.city" placeholder="如：上海市" maxlength="50" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="区县">
              <el-input v-model="form.district" placeholder="如：浦东新区" maxlength="50" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="详细地址">
          <el-input v-model="form.address" placeholder="选填，街道门牌号等" maxlength="255" />
        </el-form-item>
        <el-row :gutter="14">
          <el-col :span="12">
            <el-form-item label="负责人">
              <el-input v-model="form.contactName" placeholder="选填，默认使用当前姓名" maxlength="50" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="联系电话" prop="contactPhone">
              <el-input v-model="form.contactPhone" placeholder="选填，11位手机号" maxlength="11" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="社区备注">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="2"
            placeholder="选填，社区服务说明"
            maxlength="255"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleCreate">确定新建</el-button>
      </template>
    </el-dialog>
  </PageContainer>
</template>

<style scoped>
.panel-card {
  padding: var(--yilin-space-5);
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.04);
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: var(--yilin-space-4);
}

.panel-head-left {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.panel-icon {
  font-size: 22px;
  color: #1d4ed8;
  padding: 8px;
  border-radius: 10px;
  background-color: #eff6ff;
}

.panel-title {
  margin: 0;
  font-size: var(--yilin-font-lg);
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.panel-sub {
  margin: 4px 0 0;
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.empty-wrap {
  padding: var(--yilin-space-6) 0;
}
</style>
