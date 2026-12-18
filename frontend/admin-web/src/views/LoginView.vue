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
    <section class="brand-panel" aria-label="平台简介">
      <!-- 内联抽象品牌纹理 SVG -->
      <svg class="brand-texture" viewBox="0 0 640 800" fill="none" aria-hidden="true">
        <circle cx="520" cy="140" r="220" fill="rgba(255,255,255,0.06)" />
        <circle cx="110" cy="640" r="190" fill="rgba(255,255,255,0.05)" />
        <path
          d="M-40 480C120 360 280 560 440 440C540 365 620 420 680 390"
          stroke="rgba(255,255,255,0.14)"
          stroke-width="2"
        />
        <path
          d="M-20 530C140 410 300 610 460 490C560 415 640 470 700 440"
          stroke="rgba(255,255,255,0.08)"
          stroke-width="1.5"
        />
        <g opacity="0.18" stroke="#ffffff" stroke-width="1.2">
          <rect x="420" y="540" width="120" height="120" rx="24" />
          <circle cx="480" cy="600" r="28" />
        </g>
      </svg>

      <div class="brand-inner">
        <div class="brand-logo-row">
          <svg class="brand-svg-mark" viewBox="0 0 40 40" width="40" height="40" fill="none" aria-hidden="true">
            <rect width="40" height="40" rx="10" fill="rgba(255,255,255,0.16)" />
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
          <span class="brand-badge">颐邻云 · 智慧养老</span>
        </div>

        <h1 class="brand-title">社区养老服务管理后台</h1>
        <p class="brand-desc">面向社区调度员与区域管理员的一体化服务调度与运营管理平台。</p>

        <div class="highlight-grid">
          <div class="highlight-item">
            <div class="highlight-num">41 项</div>
            <div class="highlight-label">精细化 RBAC 权限隔离</div>
          </div>
          <div class="highlight-item">
            <div class="highlight-num">全流程</div>
            <div class="highlight-label">审核 · 派单 · 履约留痕</div>
          </div>
          <div class="highlight-item">
            <div class="highlight-num">实时响应</div>
            <div class="highlight-label">高危求助预警与处置闭环</div>
          </div>
        </div>

        <ul class="feature-list">
          <li>老人档案与居家需求辅助分级</li>
          <li>社区服务审核与智能推荐派单</li>
          <li>紧急求助受理闭环与多维运营看板</li>
        </ul>
      </div>
    </section>

    <section class="form-panel">
      <div class="form-box">
        <h2 class="form-heading">账号登录</h2>
        <p class="form-sub">请使用区域管理员或社区调度员账号登录</p>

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

        <p class="role-entry-tip">
          区域管理员与社区调度员使用同一入口，登录后按账号自动进入对应工作台
        </p>

        <div class="register-entry">
          <span>还没有管理区？</span>
          <el-button link type="primary" @click="router.push('/register')">注册区域管理员</el-button>
        </div>
      </div>

      <footer class="login-footer">
        <span>颐邻云 · 社区居家养老服务管理系统 v1.0</span>
        <span>© 2026 Yilin Care Platform</span>
      </footer>
    </section>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: grid;
  grid-template-columns: 1.08fr 1fr;
  background: var(--yilin-surface);
}

.brand-panel {
  position: relative;
  overflow: hidden;
  padding: 48px 56px;
  background: linear-gradient(155deg, #0f766e 0%, #115e59 100%);
  color: #ffffff;
  display: flex;
  align-items: center;
  justify-content: center;
}

.brand-texture {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}

.brand-inner {
  position: relative;
  z-index: 1;
  width: min(500px, 100%);
  display: flex;
  flex-direction: column;
}

.brand-logo-row {
  display: flex;
  align-items: center;
  gap: 12px;
}

.brand-badge {
  padding: 4px 12px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.16);
  font-size: var(--yilin-font-xs);
  font-weight: 600;
  letter-spacing: 0.5px;
}

.brand-title {
  margin: 28px 0 12px;
  font-size: 30px;
  font-weight: 700;
  line-height: 1.3;
}

.brand-desc {
  margin: 0 0 28px;
  font-size: var(--yilin-font-base);
  line-height: 1.7;
  color: rgba(255, 255, 255, 0.88);
}

.highlight-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 28px;
}

.highlight-item {
  padding: 14px 12px;
  border-radius: var(--yilin-radius-md);
  background: rgba(255, 255, 255, 0.1);
  border: 1px solid rgba(255, 255, 255, 0.16);
}

.highlight-num {
  font-size: 16px;
  font-weight: 700;
  color: #ffffff;
  line-height: 1.3;
}

.highlight-label {
  margin-top: 4px;
  font-size: var(--yilin-font-xs);
  color: rgba(255, 255, 255, 0.82);
  line-height: 1.4;
}

.feature-list {
  margin: 0;
  padding-left: var(--yilin-space-4);
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-2);
  font-size: var(--yilin-font-sm);
  color: rgba(255, 255, 255, 0.9);
}

.form-panel {
  padding: 40px 48px 28px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  align-items: center;
  background-color: var(--yilin-surface);
}

.form-box {
  margin: auto 0;
  width: min(400px, 100%);
}

.form-heading {
  margin: 0;
  font-size: 24px;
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

.role-entry-tip {
  margin: var(--yilin-space-4) 0 0;
  padding: 8px 12px;
  border-radius: var(--yilin-radius-sm);
  background-color: #f8fafc;
  border: 1px solid var(--yilin-border);
  font-size: var(--yilin-font-xs);
  line-height: 1.5;
  color: var(--yilin-text-secondary);
  text-align: center;
}

.register-entry {
  margin-top: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
}

.login-footer {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 20px;
  border-top: 1px solid var(--yilin-border);
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

@media (max-width: 900px) {
  .login-page {
    grid-template-columns: 1fr;
  }

  .brand-panel {
    padding: 36px 24px;
  }

  .highlight-grid {
    grid-template-columns: 1fr;
  }

  .form-panel {
    padding: 32px 24px 20px;
  }
}
</style>
