<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { Lock, User } from '@element-plus/icons-vue';
import { resolveSafeRedirect } from '@shared/index';
import { resolveDefaultAdminRoute } from '@/router';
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
    const defaultTarget = resolveDefaultAdminRoute(authStore);
    const resolved = resolveSafeRedirect(route.query.redirect, defaultTarget);
    // 基于路由元数据逐级核验 adminOnly 与 permission，避免误拦调度员合法页或误放行无权页
    const targetRoute = router.resolve(resolved);
    const blockedNames = new Set(['NotFound', 'Forbidden', 'Login', 'Register']);
    const canAccessTarget =
      targetRoute.matched.length > 0 &&
      !blockedNames.has(String(targetRoute.name ?? '')) &&
      targetRoute.matched.every((r) => {
        if (r.meta?.adminOnly && !authStore.isAreaAdmin) return false;
        if (r.meta?.permission && !authStore.hasPermission(String(r.meta.permission))) return false;
        return true;
      });
    const finalTarget = canAccessTarget ? resolved : defaultTarget;
    await router.replace(finalTarget);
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
    <main class="login-card">
      <header class="brand-header">
        <svg class="brand-svg-mark" viewBox="0 0 40 40" width="38" height="38" fill="none" aria-hidden="true">
          <rect width="40" height="40" rx="10" fill="rgba(255,255,255,0.16)" stroke="rgba(255,255,255,0.28)" />
          <path
            d="M12 21.5L20 14L28 21.5V28C28 28.5523 27.5523 29 27 29H13C12.4477 29 12 28.5523 12 28V21.5Z"
            stroke="#ffffff"
            stroke-width="2"
            stroke-linejoin="round"
          />
          <path
            d="M20 25C20 25 16.5 22.8 16.5 20.6C16.5 19.4 17.4 18.5 18.5 18.5C19.2 18.5 19.7 18.9 20 19.4C20.3 18.9 20.8 18.5 21.5 18.5C22.6 18.5 23.5 19.4 23.5 20.6C23.5 22.8 20 25 20 25Z"
            fill="#ffffff"
          />
        </svg>
        <div class="brand-text">
          <h1 class="brand-title">安颐云 · 社区养老服务管理后台</h1>
          <p class="brand-sub">区域管理员、社区调度员登录</p>
        </div>
      </header>

      <section class="form-panel">
        <h2 class="form-heading">账号登录</h2>

        <el-alert
          v-if="errorHint"
          :title="errorHint"
          type="error"
          show-icon
          :closable="false"
          class="login-alert"
        />

        <form class="login-form" novalidate @submit.prevent="handleSubmit">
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

        <div class="register-entry">
          <span>还没有管理账号？</span>
          <el-button link type="primary" @click="router.push('/register')">注册区域管理员</el-button>
        </div>
      </section>
    </main>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  padding: 24px 16px;
  display: flex;
  align-items: center;
  justify-content: center;
  background:
    radial-gradient(circle at 18% 12%, rgba(15, 118, 110, 0.1), transparent 42%),
    radial-gradient(circle at 84% 88%, rgba(17, 94, 89, 0.08), transparent 46%),
    var(--yilin-bg);
}

.login-card {
  width: min(460px, 100%);
  background: var(--yilin-surface);
  border: 1px solid var(--yilin-border-subtle);
  border-radius: 18px;
  overflow: hidden;
  box-shadow: 0 20px 44px -22px rgba(15, 23, 42, 0.16);
}

.brand-header {
  padding: 24px 28px;
  background:
    radial-gradient(circle at 86% 14%, rgba(94, 234, 212, 0.2), transparent 46%),
    linear-gradient(155deg, #0f766e 0%, #115e59 60%, #0d4a46 100%);
  color: #ffffff;
  display: flex;
  align-items: center;
  gap: 14px;
}

.brand-text {
  min-width: 0;
}

.brand-title {
  margin: 0;
  font-size: 19px;
  font-weight: 700;
  line-height: 1.3;
  color: #ffffff;
}

.brand-sub {
  margin: 4px 0 0;
  font-size: var(--yilin-font-sm);
  font-weight: 500;
  color: rgba(255, 255, 255, 0.9);
}

.form-panel {
  padding: 28px;
}

.form-heading {
  margin: 0 0 20px;
  font-size: var(--yilin-font-xl);
  font-weight: 700;
  color: var(--yilin-text-primary);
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

.register-entry {
  margin-top: 18px;
  padding-top: 16px;
  border-top: 1px solid var(--yilin-border-subtle);
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
}

@media (max-width: 480px) {
  .brand-header,
  .form-panel {
    padding: 22px 20px;
  }
}
</style>
