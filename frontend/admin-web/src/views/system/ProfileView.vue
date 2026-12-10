<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { RoleLabelMap } from '@shared/index';
import { changePasswordApi, updateProfileApi } from '@/api/auth';
import { useAuthStore } from '@/stores/auth';
import PageContainer from '@/components/PageContainer.vue';

const PASSWORD_STRENGTH_RE = /^(?=.*[A-Za-z])(?=.*\d)\S{8,32}$/;
const PHONE_RE = /^1[3-9]\d{9}$/;
const INITIAL_PASSWORD = 'Yilin@2026';

const router = useRouter();
const authStore = useAuthStore();

const activeTab = ref<'profile' | 'password'>('profile');

const profileFormRef = ref<FormInstance>();
const profileSubmitting = ref(false);
const profileForm = reactive({
  realName: '',
  phone: '',
});

const passwordFormRef = ref<FormInstance>();
const passwordSubmitting = ref(false);
const passwordForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
});

const currentUser = computed(() => authStore.user);

const formattedLastLoginTime = computed(() => {
  const raw = currentUser.value?.lastLoginTime;
  if (!raw) return '-';
  return raw.replace('T', ' ').slice(0, 19);
});

watch(
  () => authStore.user,
  (user) => {
    if (user) {
      profileForm.realName = user.realName ?? '';
      profileForm.phone = user.phone ?? '';
    }
  },
  { immediate: true },
);

const profileRules: FormRules = {
  realName: [
    {
      validator: (_rule, value: string, callback) => {
        const trimmed = (value ?? '').trim();
        if (!trimmed) {
          callback(new Error('真实姓名不能为空'));
          return;
        }
        if (trimmed.length > 50) {
          callback(new Error('真实姓名长度不能超过50个字符'));
          return;
        }
        callback();
      },
      trigger: 'blur',
    },
  ],
  phone: [
    { required: true, message: '联系电话不能为空', trigger: 'blur' },
    { pattern: PHONE_RE, message: '请输入正确的11位手机号', trigger: 'blur' },
  ],
};

const passwordRules: FormRules = {
  oldPassword: [{ required: true, message: '请输入原密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (!PASSWORD_STRENGTH_RE.test(value || '')) {
          callback(new Error('新密码需为8-32位且同时包含字母和数字（不可含空格）'));
          return;
        }
        if (value === passwordForm.oldPassword) {
          callback(new Error('新密码不能与原密码相同'));
          return;
        }
        if (value === INITIAL_PASSWORD) {
          callback(new Error('新密码不能与系统初始口令相同'));
          return;
        }
        callback();
      },
      trigger: 'blur',
    },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (value !== passwordForm.newPassword) {
          callback(new Error('两次输入的新密码不一致'));
          return;
        }
        callback();
      },
      trigger: 'blur',
    },
  ],
};

async function handleSaveProfile() {
  if (!profileFormRef.value) return;
  const valid = await profileFormRef.value.validate().catch(() => false);
  if (!valid) return;

  profileSubmitting.value = true;
  try {
    await updateProfileApi({
      realName: profileForm.realName.trim(),
      phone: profileForm.phone.trim(),
    });
    await authStore.fetchCurrentUser();
    ElMessage.success('个人资料已更新');
  } finally {
    profileSubmitting.value = false;
  }
}

async function handleChangePassword() {
  if (!passwordFormRef.value) return;
  const valid = await passwordFormRef.value.validate().catch(() => false);
  if (!valid) return;

  passwordSubmitting.value = true;
  try {
    await changePasswordApi({
      oldPassword: passwordForm.oldPassword,
      newPassword: passwordForm.newPassword,
      confirmPassword: passwordForm.confirmPassword,
    });
    ElMessage.success('密码已修改，请重新登录');
    authStore.clearSession();
    await router.replace('/login');
  } finally {
    passwordSubmitting.value = false;
  }
}
</script>

<template>
  <PageContainer class="profile-page">
    <section class="yilin-card profile-card">
      <div class="page-head">
        <div>
          <h2 class="page-title">个人中心</h2>
          <p class="page-sub">查看当前账号档案、维护个人联系方式或定期更新登录密码</p>
        </div>
      </div>

      <el-tabs v-model="activeTab" class="profile-tabs">
        <el-tab-pane label="个人资料" name="profile">
          <div class="tab-grid">
            <el-descriptions :column="1" border class="readonly-desc">
              <el-descriptions-item label="登录账号">
                {{ currentUser?.username || '-' }}
              </el-descriptions-item>
              <el-descriptions-item label="所属社区">
                {{ currentUser?.communityName || '全平台' }}
              </el-descriptions-item>
              <el-descriptions-item label="拥有角色">
                <el-tag
                  v-for="role in currentUser?.roles || []"
                  :key="role"
                  size="small"
                  style="margin-right: 6px"
                >
                  {{ RoleLabelMap[role] ?? role }}
                </el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="最近登录">
                {{ formattedLastLoginTime }}
              </el-descriptions-item>
            </el-descriptions>

            <el-form
              ref="profileFormRef"
              :model="profileForm"
              :rules="profileRules"
              label-width="96px"
              class="edit-form"
            >
              <el-form-item label="真实姓名" prop="realName">
                <el-input
                  v-model="profileForm.realName"
                  maxlength="50"
                  placeholder="请输入真实姓名"
                  clearable
                />
              </el-form-item>
              <el-form-item label="联系电话" prop="phone">
                <el-input
                  v-model="profileForm.phone"
                  maxlength="11"
                  placeholder="请输入11位手机号"
                  clearable
                />
              </el-form-item>
              <el-form-item>
                <el-button
                  type="primary"
                  native-type="button"
                  :loading="profileSubmitting"
                  @click="handleSaveProfile"
                >
                  保存资料
                </el-button>
              </el-form-item>
            </el-form>
          </div>
        </el-tab-pane>

        <el-tab-pane label="修改密码" name="password">
          <el-alert
            type="info"
            :closable="false"
            show-icon
            class="pwd-tip"
            title="安全要求：新密码长度需为 8-32 位，同时包含字母和数字，且不可与原密码或系统初始口令相同。改密后当前会话将立即失效。"
          />

          <el-form
            ref="passwordFormRef"
            :model="passwordForm"
            :rules="passwordRules"
            label-width="110px"
            class="pwd-form"
          >
            <el-form-item label="原密码" prop="oldPassword">
              <el-input
                v-model="passwordForm.oldPassword"
                type="password"
                show-password
                autocomplete="current-password"
                placeholder="请输入当前登录密码"
              />
            </el-form-item>
            <el-form-item label="新密码" prop="newPassword">
              <el-input
                v-model="passwordForm.newPassword"
                type="password"
                show-password
                autocomplete="new-password"
                placeholder="8-32位字母与数字组合"
              />
            </el-form-item>
            <el-form-item label="确认新密码" prop="confirmPassword">
              <el-input
                v-model="passwordForm.confirmPassword"
                type="password"
                show-password
                autocomplete="new-password"
                placeholder="请再次输入新密码"
              />
            </el-form-item>
            <el-form-item>
              <el-button
                type="primary"
                native-type="button"
                :loading="passwordSubmitting"
                @click="handleChangePassword"
              >
                确认修改密码
              </el-button>
            </el-form-item>
          </el-form>
        </el-tab-pane>
      </el-tabs>
    </section>
  </PageContainer>
</template>

<style scoped>
.profile-page {
  max-width: 820px;
}

.profile-card {
  padding: var(--yilin-space-5);
}

.page-head {
  margin-bottom: var(--yilin-space-3);
}

.page-title {
  margin: 0;
  font-size: var(--yilin-font-xl);
  font-weight: 700;
  color: var(--yilin-text-primary);
}

.page-sub {
  margin: var(--yilin-space-2) 0 0;
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
}

.tab-grid {
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-5);
  padding-top: var(--yilin-space-2);
}

.readonly-desc {
  max-width: 560px;
}

.edit-form,
.pwd-form {
  max-width: 460px;
}

.pwd-tip {
  margin-bottom: var(--yilin-space-4);
  max-width: 620px;
}
</style>
