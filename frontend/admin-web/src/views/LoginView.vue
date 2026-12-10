<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { Lock, User } from '@element-plus/icons-vue';
import { useAuthStore } from '@/stores/auth';

const route = useRoute();
const router = useRouter();
const authStore = useAuthStore();

const loading = ref(false);
const errorHint = ref('');

const form = reactive({
  username: '',
  password: '',
});


async function handleSubmit() {
  errorHint.value = '';
  if (!form.username.trim() || !form.password) {
    errorHint.value = '请输入登录账号和密码';
    return;
  }

  loading.value = true;
  try {
    await authStore.login({
      username: form.username.trim(),
      password: form.password,
    });
    ElMessage.success('登录成功');
    const redirect = (route.query.redirect as string) || '/dashboard';
    await router.replace(redirect);
  } catch (err) {
    const msg = err instanceof Error ? err.message : '登录失败，请检查账号和密码';
    errorHint.value = msg;
  } finally {
    loading.value = false;
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-card">
      <section class="brand-panel" aria-label="平台简介">
        <div class="brand-badge">颐邻云 · 智慧养老</div>
        <h1 class="brand-title">社区养老服务管理后台</h1>
        <p class="brand-desc">面向社区工作人员与系统管理员的一体化服务调度与运营管理平台。</p>
        <ul class="feature-list">
          <li>老人档案与居家需求分级</li>
          <li>服务预约审核与智能辅助派单</li>
          <li>紧急事件处置与多维运营看板</li>
        </ul>
      </section>

      <section class="form-panel">
        <h2 class="form-heading">账号登录</h2>
        <p class="form-sub">请使用管理员或社区工作人员账号登录</p>

        <el-alert
          v-if="errorHint"
          :title="errorHint"
          type="error"
          show-icon
          :closable="false"
          class="login-alert"
        />

        <form class="login-form" @submit.prevent="handleSubmit">
          <div class="field-group">
            <label for="login-username" class="field-label">登录账号</label>
            <el-input
              id="login-username"
              v-model="form.username"
              name="username"
              size="large"
              placeholder="请输入登录账号"
              autocomplete="username"
              spellcheck="false"
              autocapitalize="off"
              autocorrect="off"
              required
              :prefix-icon="User"
            />
          </div>

          <div class="field-group">
            <label for="login-password" class="field-label">登录密码</label>
            <el-input
              id="login-password"
              v-model="form.password"
              name="password"
              type="password"
              size="large"
              placeholder="请输入密码"
              autocomplete="current-password"
              show-password
              required
              :prefix-icon="Lock"
            />
          </div>

          <el-button
            type="primary"
            size="large"
            native-type="submit"
            :loading="loading"
            class="submit-btn"
          >
            登录管理后台
          </el-button>
        </form>
      </section>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: var(--yilin-space-5);
  background: radial-gradient(circle at top left, #ecfdf5 0%, #f5f7fa 45%, #f0f9ff 100%);
}

.login-card {
  width: min(880px, 100%);
  display: grid;
  grid-template-columns: 1fr 1.05fr;
  background: var(--yilin-surface);
  border: 1px solid var(--yilin-border);
  border-radius: var(--yilin-radius-lg);
  overflow: hidden;
  box-shadow: 0 18px 40px -24px rgba(15, 118, 110, 0.28);
}

.brand-panel {
  padding: var(--yilin-space-6);
  background: linear-gradient(155deg, #0f766e 0%, #115e59 100%);
  color: #ffffff;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.brand-badge {
  align-self: flex-start;
  padding: var(--yilin-space-1) var(--yilin-space-3);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.16);
  font-size: var(--yilin-font-xs);
  font-weight: 600;
  letter-spacing: 0.5px;
}

.brand-title {
  margin: var(--yilin-space-5) 0 var(--yilin-space-3);
  font-size: 24px;
  font-weight: 700;
  line-height: 1.35;
}

.brand-desc {
  margin: 0 0 var(--yilin-space-6);
  font-size: var(--yilin-font-base);
  line-height: 1.7;
  color: rgba(255, 255, 255, 0.85);
}

.feature-list {
  margin: 0;
  padding-left: var(--yilin-space-4);
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-2);
  font-size: var(--yilin-font-sm);
  color: rgba(255, 255, 255, 0.92);
}

.form-panel {
  padding: var(--yilin-space-6);
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.form-heading {
  margin: 0;
  font-size: var(--yilin-font-xl);
  font-weight: 700;
  color: var(--yilin-text-primary);
}

.form-sub {
  margin: var(--yilin-space-2) 0 var(--yilin-space-5);
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-muted);
}

.login-alert {
  margin-bottom: var(--yilin-space-4);
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-4);
}

.field-group {
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-2);
}

.field-label {
  font-size: var(--yilin-font-sm);
  font-weight: 600;
  color: var(--yilin-text-secondary);
}

.submit-btn {
  margin-top: var(--yilin-space-2);
  width: 100%;
  font-weight: 600;
}

@media (max-width: 768px) {
  .login-card {
    grid-template-columns: 1fr;
  }

  .brand-panel {
    padding: var(--yilin-space-5);
  }

  .form-panel {
    padding: var(--yilin-space-6) var(--yilin-space-5);
  }
}
</style>
