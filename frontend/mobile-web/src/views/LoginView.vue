<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { showFailToast, showSuccessToast } from 'vant';
import { useMobileAuthStore } from '@/stores/auth';

const route = useRoute();
const router = useRouter();
const authStore = useMobileAuthStore();

const loading = ref(false);
const showPassword = ref(false);
const errorHint = ref('');

const form = reactive({
  username: '',
  password: '',
});


async function handleSubmit() {
  errorHint.value = '';
  if (!form.username.trim() || !form.password) {
    errorHint.value = '请先输入您的账号和密码';
    return;
  }

  loading.value = true;
  try {
    await authStore.login({
      username: form.username.trim(),
      password: form.password,
    });
    if (authStore.isAdmin) {
      await authStore.logout();
      errorHint.value = '请使用管理后台';
      showFailToast('请使用管理后台');
      return;
    }
    showSuccessToast('登录成功');
    const redirect = (route.query.redirect as string) || '';
    if (authStore.isStaff) {
      await router.replace(redirect.startsWith('/staff') ? redirect : '/staff/tasks');
    } else {
      await router.replace(
        redirect && !redirect.startsWith('/staff') && redirect !== '/login' ? redirect : '/home',
      );
    }
  } catch (err) {
    errorHint.value = err instanceof Error ? err.message : '登录失败，请核对账号和密码';
  } finally {
    loading.value = false;
  }
}
</script>

<template>
  <div class="login-screen">
    <section class="hero-header">
      <div class="hero-badge">颐邻云 · 居家养老</div>
      <h1 class="hero-title">社区养老服务平台</h1>
      <p class="hero-subtitle">字体大 · 操作简 · 贴心服务 · 家人安心</p>
    </section>

    <section class="login-card elder-card">
      <h2 class="card-heading">账号登录</h2>

      <div v-if="errorHint" class="error-banner" role="alert">
        {{ errorHint }}
      </div>

      <form class="elder-form" @submit.prevent="handleSubmit">
        <div class="form-field">
          <label for="mobile-username" class="field-label">您的账号</label>
          <input
            id="mobile-username"
            v-model="form.username"
            name="username"
            type="text"
            class="field-input"
            placeholder="请输入您的账号"
            autocomplete="username"
            spellcheck="false"
            autocapitalize="off"
            autocorrect="off"
            enterkeyhint="next"
            required
          />
        </div>

        <div class="form-field">
          <label for="mobile-password" class="field-label">登录密码</label>
          <div class="password-row">
            <input
              id="mobile-password"
              v-model="form.password"
              name="password"
              :type="showPassword ? 'text' : 'password'"
              class="field-input"
              placeholder="请输入密码"
              autocomplete="current-password"
              enterkeyhint="done"
              required
            />
            <button
              type="button"
              class="toggle-pwd-btn touch-target"
              :aria-label="showPassword ? '隐藏密码' : '显示密码'"
              @click="showPassword = !showPassword"
            >
              {{ showPassword ? '隐藏' : '显示' }}
            </button>
          </div>
        </div>

        <van-button
          type="primary"
          size="large"
          block
          round
          native-type="submit"
          :loading="loading"
          class="submit-action"
        >
          立即登录
        </van-button>
      </form>
    </section>
  </div>
</template>

<style scoped>
.login-screen {
  min-block-size: 100dvh;
  padding: 1.5rem 1rem 2rem;
  display: flex;
  flex-direction: column;
  gap: 1.25rem;
}

.hero-header {
  padding: 1.5rem 1.25rem;
  border-radius: 16px;
  background: linear-gradient(145deg, #0f766e 0%, #115e59 100%);
  color: #ffffff;
}

.hero-badge {
  display: inline-block;
  padding: 0.25rem 0.75rem;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.18);
  font-size: 0.9rem;
  font-weight: 600;
}

.hero-title {
  margin: 0.75rem 0 0.4rem;
  font-size: var(--elder-scale-hero);
  font-weight: 700;
  line-height: 1.3;
}

.hero-subtitle {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: rgba(255, 255, 255, 0.9);
}

.card-heading {
  margin: 0 0 1rem;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.error-banner {
  margin-bottom: 1rem;
  padding: 0.75rem 0.9rem;
  border-radius: 10px;
  background-color: var(--elder-urgent-soft);
  border: 1px solid #fecaca;
  color: #991b1b;
  font-size: var(--elder-scale-body);
  font-weight: 600;
}

.elder-form {
  display: flex;
  flex-direction: column;
  gap: 1.1rem;
}

.form-field {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.field-label {
  font-size: var(--elder-scale-body);
  font-weight: 600;
  color: var(--elder-text-primary);
}

.field-input {
  width: 100%;
  min-block-size: 50px;
  padding: 0.65rem 0.9rem;
  border: 1.5px solid #cbd5e1;
  border-radius: 10px;
  background-color: #ffffff;
  color: var(--elder-text-primary);
  font-size: var(--elder-scale-body);
}

.password-row {
  display: flex;
  align-items: stretch;
  gap: 0.5rem;
}

.password-row .field-input {
  flex: 1;
  min-inline-size: 0;
}

.toggle-pwd-btn {
  padding: 0 0.9rem;
  border: 1.5px solid #cbd5e1;
  border-radius: 10px;
  background-color: #f8fafc;
  color: var(--elder-text-secondary);
  font-size: var(--elder-scale-body);
  font-weight: 600;
  cursor: pointer;
  flex-shrink: 0;
}

.submit-action {
  margin-top: 0.35rem;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}
</style>
