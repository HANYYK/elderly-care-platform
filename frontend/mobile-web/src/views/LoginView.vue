<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { showFailToast, showSuccessToast } from 'vant';
import {
  resolveSafeRedirect,
  sanitizeTel,
  type PublicCommunityContactVO,
} from '@shared/index';
import { getPublicCommunityContactsApi } from '@/api/auth';
import { dismissKeyboard } from '@/composables/useMobileViewport';
import { useMobileAuthStore } from '@/stores/auth';

const route = useRoute();
const router = useRouter();
const authStore = useMobileAuthStore();

const loading = ref(false);
const showPassword = ref(false);
const errorHint = ref('');
const helpDialogOpen = ref(false);
const contactsLoading = ref(false);
const communityContacts = ref<PublicCommunityContactVO[]>([]);
const passwordInputRef = ref<HTMLInputElement | null>(null);

const form = reactive({
  username: '',
  password: '',
});

function focusPasswordInput() {
  passwordInputRef.value?.focus();
}

async function handleContactCommunity() {
  await dismissKeyboard();
  helpDialogOpen.value = true;
  if (communityContacts.value.length > 0 || contactsLoading.value) {
    return;
  }
  contactsLoading.value = true;
  try {
    const res = await getPublicCommunityContactsApi();
    communityContacts.value = res.data ?? [];
  } catch {
    communityContacts.value = [];
  } finally {
    contactsLoading.value = false;
  }
}

async function handleSubmit() {
  if (loading.value) return;
  await dismissKeyboard();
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
    if (authStore.isPortalManager) {
      await authStore.logout();
      errorHint.value = '请使用管理后台';
      showFailToast('请使用管理后台');
      return;
    }
    showSuccessToast('登录成功');
    if (authStore.isWorker) {
      await router.replace(
        resolveSafeRedirect(route.query.redirect, '/staff/workbench', { allowPrefix: '/staff' }),
      );
    } else {
      await router.replace(
        resolveSafeRedirect(route.query.redirect, '/home', { disallowPrefix: '/staff' }),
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
      <svg
        class="hero-bg-svg"
        viewBox="0 0 360 160"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        aria-hidden="true"
      >
        <circle cx="310" cy="24" r="68" fill="rgba(255, 255, 255, 0.08)" />
        <circle cx="265" cy="128" r="46" fill="rgba(255, 255, 255, 0.06)" />
        <path
          d="M0 128C64 102 128 148 202 118C264 92 316 112 360 96V160H0V128Z"
          fill="rgba(255, 255, 255, 0.08)"
        />
      </svg>

      <div class="hero-content">
        <div class="hero-brand-row">
          <span class="hero-logo-box" aria-hidden="true">
            <svg viewBox="0 0 32 32" width="24" height="24" fill="none">
              <path
                d="M16 4L5 13V26C5 27.1 5.9 28 7 28H25C26.1 28 27 27.1 27 26V13L16 4Z"
                stroke="currentColor"
                stroke-width="2.2"
                stroke-linejoin="round"
              />
              <path
                d="M16 22.5C16 22.5 11.2 19.3 11.2 15.8C11.2 14.1 12.5 12.8 14.1 12.8C15 12.8 15.6 13.3 16 13.9C16.4 13.3 17 12.8 17.9 12.8C19.5 12.8 20.8 14.1 20.8 15.8C20.8 19.3 16 22.5 16 22.5Z"
                fill="currentColor"
              />
            </svg>
          </span>
          <span class="hero-wordmark">安颐云</span>
        </div>
        <h1 class="hero-title">社区养老服务平台</h1>
      </div>
    </section>

    <section class="login-card elder-card">
      <h2 class="elder-section-heading card-heading">账号登录</h2>

      <div v-if="errorHint" class="error-banner" role="alert">
        {{ errorHint }}
      </div>

      <form class="elder-form" novalidate @submit.prevent="handleSubmit">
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
            @keydown.enter.prevent="focusPasswordInput"
          />
        </div>

        <div class="form-field">
          <label for="mobile-password" class="field-label">登录密码</label>
          <div class="password-input-wrap">
            <input
              id="mobile-password"
              ref="passwordInputRef"
              v-model="form.password"
              name="password"
              :type="showPassword ? 'text' : 'password'"
              class="field-input password-input"
              placeholder="请输入密码"
              autocomplete="current-password"
              enterkeyhint="done"
            />
            <button
              type="button"
              class="toggle-pwd-icon touch-target"
              :aria-label="showPassword ? '隐藏密码' : '显示密码'"
              @click="showPassword = !showPassword"
            >
              <van-icon :name="showPassword ? 'eye-o' : 'closed-eye'" size="22" />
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

      <div class="login-help-row">
        <button type="button" class="help-link-btn touch-target" @click="handleContactCommunity">
          <van-icon name="service-o" size="18" aria-hidden="true" />
          <span>忘记密码？联系社区</span>
        </button>
      </div>
    </section>

    <van-dialog
      v-model:show="helpDialogOpen"
      teleport="body"
      close-on-popstate
      title="联系社区服务驿站"
      confirm-button-text="我知道了"
      confirm-button-color="#0f766e"
    >
      <div class="help-dialog-body">
        <p class="help-dialog-desc">
          如您忘记账号密码、需要协助开通长辈账号或绑定家属关系，请联系所在社区值班服务台（每日 08:00 - 18:00）：
        </p>
        <div v-if="contactsLoading" class="help-loading">正在获取社区服务电话…</div>
        <ul v-else-if="communityContacts.length > 0" class="help-contact-list">
          <li v-for="c in communityContacts" :key="c.id" class="help-contact-item">
            <div class="help-comm-name">{{ c.communityName }}</div>
            <div class="help-comm-person">
              <span>联系人：{{ c.contactName }}</span>
              <a
                v-if="sanitizeTel(c.contactPhone)"
                :href="`tel:${sanitizeTel(c.contactPhone)}`"
                class="help-tel-link"
              >
                <van-icon name="phone-o" size="15" aria-hidden="true" />
                {{ c.contactPhone }}
              </a>
            </div>
          </li>
        </ul>
        <p v-else class="help-fallback">
          暂未查到电话，请联系社区居委会或网格员
        </p>
      </div>
    </van-dialog>
  </div>
</template>

<style scoped>
.login-screen {
  block-size: 100%;
  overflow-y: auto;
  overflow-x: hidden;
  overscroll-behavior-y: contain;
  -webkit-overflow-scrolling: touch;
  padding:
    max(1.25rem, env(safe-area-inset-top, 0px))
    max(1rem, env(safe-area-inset-right, 0px))
    max(1.75rem, env(safe-area-inset-bottom, 0px))
    max(1rem, env(safe-area-inset-left, 0px));
  display: flex;
  flex-direction: column;
  gap: 1.25rem;
}

.login-screen::before,
.login-screen::after {
  content: '';
  flex: 1 0 0;
}

.help-dialog-body {
  padding: 0.75rem 1.25rem 1rem;
  max-height: 48vh;
  max-height: 48dvh;
  overflow-y: auto;
  overscroll-behavior: contain;
  -webkit-overflow-scrolling: touch;
  text-align: left;
  font-size: var(--elder-scale-small);
  line-height: 1.6;
  color: var(--elder-text-secondary);
}

.help-dialog-desc {
  margin: 0 0 0.75rem;
}

.help-loading,
.help-fallback {
  margin: 0;
  color: var(--elder-text-muted);
}

.help-contact-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
}

.help-contact-item {
  padding: 0.6rem 0.75rem;
  border-radius: 10px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
}

.help-comm-name {
  font-weight: 700;
  color: var(--elder-text-primary);
  margin-bottom: 0.25rem;
}

.help-comm-person {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;
}

.help-tel-link {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  min-height: 40px;
  padding: 0.2rem 0.55rem;
  border-radius: 999px;
  background: #ecfdf5;
  color: #0f5f59;
  font-weight: 700;
  text-decoration: none;
}

.hero-header {
  position: relative;
  overflow: hidden;
  padding: 1.25rem 1.25rem 1.35rem;
  border-radius: 16px;
  background: var(--elder-hero-gradient);
  color: #ffffff;
  box-shadow: 0 6px 18px rgba(15, 118, 110, 0.22);
}

.hero-bg-svg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}

.hero-content {
  position: relative;
  z-index: 1;
}

.hero-brand-row {
  display: flex;
  align-items: center;
  gap: 0.6rem;
}

.hero-logo-box {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.18);
  border: 1px solid rgba(255, 255, 255, 0.28);
  color: #ffffff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.hero-wordmark {
  font-size: var(--elder-scale-body);
  font-weight: 700;
  letter-spacing: 0.04em;
  color: #ffffff;
}

.hero-title {
  margin: 0.75rem 0 0;
  font-size: var(--elder-scale-hero);
  font-weight: 700;
  line-height: 1.3;
}

.card-heading {
  margin: 0 0 1rem;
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
  min-block-size: var(--elder-touch-min);
  padding: 0.65rem 0.9rem;
  border: 1.5px solid #cbd5e1;
  border-radius: 10px;
  background-color: #ffffff;
  color: var(--elder-text-primary);
  font-size: var(--elder-scale-body);
}

.password-input-wrap {
  position: relative;
  display: flex;
  align-items: center;
}

.password-input {
  padding-right: calc(var(--elder-touch-min) + 0.5rem);
}

.toggle-pwd-icon {
  position: absolute;
  right: 0.25rem;
  top: 50%;
  transform: translateY(-50%);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: none;
  background: transparent;
  color: var(--elder-text-muted);
  cursor: pointer;
}

.submit-action {
  margin-top: 0.35rem;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.login-help-row {
  margin-top: 0.85rem;
  display: flex;
  justify-content: center;
}

.help-link-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  border: none;
  background: transparent;
  color: var(--elder-brand-text);
  font-size: var(--elder-scale-small);
  font-weight: 600;
  cursor: pointer;
}
</style>
