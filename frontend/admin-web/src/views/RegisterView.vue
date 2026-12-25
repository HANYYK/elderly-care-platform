<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { Lock, OfficeBuilding, Phone, Refresh, User } from '@element-plus/icons-vue';
import { getCaptchaApi, registerAreaAdminApi } from '@/api/auth';

const router = useRouter();
const formRef = ref<FormInstance>();
const loading = ref(false);
const captchaLoading = ref(false);
const errorHint = ref('');
const captchaQuestion = ref('');

const PASSWORD_REGEX = /^(?=.*[A-Za-z])(?=.*\d)\S{8,32}$/;

const form = reactive({
  username: '',
  password: '',
  confirmPassword: '',
  realName: '',
  phone: '',
  communityName: '',
  captchaId: '',
  captchaAnswer: '',
});

const rules: FormRules = {
  username: [
    { required: true, message: '请输入登录账号', trigger: 'blur' },
    { min: 3, max: 50, message: '登录账号长度需在 3 到 50 个字符之间', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_.-]+$/, message: '仅支持字母、数字及 _ . - 符号', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入登录密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (!value || !PASSWORD_REGEX.test(value)) {
          callback(new Error('密码需为 8-32 位且同时包含字母和数字'));
          return;
        }
        callback();
      },
      trigger: 'blur',
    },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入登录密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (value !== form.password) {
          callback(new Error('两次输入的密码不一致'));
          return;
        }
        callback();
      },
      trigger: 'blur',
    },
  ],
  realName: [
    { required: true, message: '请输入您的姓名', trigger: 'blur' },
    { max: 50, message: '姓名长度不能超过 50 个字符', trigger: 'blur' },
  ],
  phone: [
    { pattern: /^$|^1[3-9]\d{9}$/, message: '请输入正确的 11 位手机号或留空', trigger: 'blur' },
  ],
  communityName: [
    { required: true, message: '请输入首个社区名称', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        const len = (value || '').trim().length;
        if (len < 2 || len > 50) {
          callback(new Error('社区名称长度需在 2 到 50 个字符之间'));
          return;
        }
        callback();
      },
      trigger: 'blur',
    },
  ],
  captchaAnswer: [{ required: true, message: '请输入算术验证码结果', trigger: 'blur' }],
};

async function loadCaptcha() {
  captchaLoading.value = true;
  try {
    const res = await getCaptchaApi();
    form.captchaId = res.data.captchaId;
    captchaQuestion.value = res.data.question;
    form.captchaAnswer = '';
  } catch {
    captchaQuestion.value = '获取失败，点击刷新';
  } finally {
    captchaLoading.value = false;
  }
}

async function handleRegister() {
  errorHint.value = '';
  if (!formRef.value) return;
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) return;

  loading.value = true;
  try {
    await registerAreaAdminApi({
      username: form.username.trim(),
      password: form.password,
      realName: form.realName.trim(),
      phone: form.phone.trim() || undefined,
      communityName: form.communityName.trim(),
      captchaId: form.captchaId,
      captchaAnswer: form.captchaAnswer.trim(),
    });
    ElMessage.success('注册成功，请登录');
    await router.replace('/login');
  } catch (err) {
    errorHint.value = err instanceof Error ? err.message : '注册失败，请检查填写信息';
    // 验证码校验一次即作废，失败后主动换新题便于用户重试
    await loadCaptcha();
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  loadCaptcha();
});
</script>

<template>
  <div class="register-page">
    <main class="register-card">
      <header class="register-header">
        <h1 class="form-heading">区域管理员注册</h1>
      </header>

      <section class="form-panel">
        <el-alert
          v-if="errorHint"
          :title="errorHint"
          type="error"
          show-icon
          :closable="false"
          style="margin-bottom: 16px"
        />

        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="handleRegister">
          <el-row :gutter="14">
            <el-col :xs="24" :sm="12">
              <el-form-item label="登录账号" prop="username">
                <el-input
                  v-model="form.username"
                  placeholder="3-50位字母/数字/._-"
                  :prefix-icon="User"
                  autocomplete="username"
                />
              </el-form-item>
            </el-col>
            <el-col :xs="24" :sm="12">
              <el-form-item label="真实姓名" prop="realName">
                <el-input v-model="form.realName" placeholder="请输入姓名" />
              </el-form-item>
            </el-col>
          </el-row>

          <el-row :gutter="14">
            <el-col :xs="24" :sm="12">
              <el-form-item label="登录密码" prop="password">
                <el-input
                  v-model="form.password"
                  type="password"
                  show-password
                  placeholder="8-32位含字母和数字"
                  :prefix-icon="Lock"
                  autocomplete="new-password"
                />
              </el-form-item>
            </el-col>
            <el-col :xs="24" :sm="12">
              <el-form-item label="确认密码" prop="confirmPassword">
                <el-input
                  v-model="form.confirmPassword"
                  type="password"
                  show-password
                  placeholder="请再次输入密码"
                  :prefix-icon="Lock"
                  autocomplete="new-password"
                />
              </el-form-item>
            </el-col>
          </el-row>

          <el-row :gutter="14">
            <el-col :xs="24" :sm="12">
              <el-form-item label="首个社区名称" prop="communityName">
                <el-input
                  v-model="form.communityName"
                  placeholder="如：梧桐苑社区"
                  :prefix-icon="OfficeBuilding"
                />
                <div class="field-hint">注册时将创建并绑定此社区</div>
              </el-form-item>
            </el-col>
            <el-col :xs="24" :sm="12">
              <el-form-item label="联系电话（选填）" prop="phone">
                <el-input v-model="form.phone" placeholder="11位手机号" :prefix-icon="Phone" />
              </el-form-item>
            </el-col>
          </el-row>

          <el-form-item label="人机验证" prop="captchaAnswer">
            <div class="captcha-row">
              <div class="captcha-question" aria-live="polite">
                {{ captchaQuestion || '加载中...' }}
              </div>
              <el-input
                v-model="form.captchaAnswer"
                placeholder="输入计算结果"
                style="flex: 1"
                @keyup.enter="handleRegister"
              />
              <el-button :icon="Refresh" :loading="captchaLoading" @click="loadCaptcha">换一题</el-button>
            </div>
          </el-form-item>

          <el-button
            type="primary"
            size="large"
            native-type="submit"
            :loading="loading"
            class="submit-btn"
          >
            注册
          </el-button>
        </el-form>

        <div class="bottom-links">
          <span>已有管理后台账号？</span>
          <el-button link type="primary" @click="router.push('/login')">返回登录</el-button>
        </div>
      </section>
    </main>
  </div>
</template>

<style scoped>
.register-page {
  min-height: 100vh;
  padding: 28px 16px;
  display: flex;
  align-items: center;
  justify-content: center;
  background:
    radial-gradient(circle at 18% 12%, rgba(30, 64, 175, 0.08), transparent 42%),
    radial-gradient(circle at 84% 88%, rgba(15, 118, 110, 0.08), transparent 46%),
    var(--yilin-bg);
}

.register-card {
  width: min(580px, 100%);
  background: var(--yilin-surface);
  border: 1px solid var(--yilin-border-subtle);
  border-radius: 18px;
  overflow: hidden;
  box-shadow: 0 20px 44px -22px rgba(15, 23, 42, 0.16);
}

.register-header {
  padding: 22px 28px;
  background: linear-gradient(155deg, #16294d 0%, #0f1e3a 100%);
  color: #ffffff;
}

.form-heading {
  margin: 0;
  font-size: var(--yilin-font-xl);
  font-weight: 700;
  color: #ffffff;
}

.form-panel {
  padding: 24px 28px 28px;
}

.field-hint {
  margin-top: 4px;
  font-size: var(--yilin-font-sm);
  line-height: 1.4;
  color: var(--yilin-text-muted);
}

.captcha-row {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 10px;
}

.captcha-question {
  min-width: 106px;
  height: 36px;
  padding: 0 12px;
  border-radius: var(--yilin-radius-sm);
  background: #f1f5f9;
  border: 1px solid var(--yilin-border);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 15px;
  font-variant-numeric: tabular-nums;
  color: #0f172a;
  letter-spacing: 0.5px;
}

.submit-btn {
  width: 100%;
  margin-top: 8px;
  font-weight: 600;
}

.bottom-links {
  margin-top: 18px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
}

@media (max-width: 600px) {
  .register-header,
  .form-panel {
    padding: 20px;
  }
}
</style>
