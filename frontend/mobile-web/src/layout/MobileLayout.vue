<script setup lang="ts">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { showToast } from 'vant';
import { useMobileAuthStore } from '@/stores/auth';

const route = useRoute();
const router = useRouter();
const authStore = useMobileAuthStore();

const pageTitle = computed(() => (route.meta.title as string) || '颐邻云');
const showBack = computed(() => Boolean(route.meta.showBack));

function handleBack() {
  if (window.history.length > 1) {
    router.back();
  } else {
    router.replace(authStore.defaultRoutePath);
  }
}

function handleToggleText() {
  const enabled = authStore.toggleLargeText();
  showToast(enabled ? '已开启长辈大字版' : '已切换为标准字体');
}
</script>

<template>
  <div class="mobile-layout">
    <header class="mobile-topbar">
      <div class="topbar-left">
        <button
          v-if="showBack"
          type="button"
          class="back-btn touch-target"
          aria-label="返回上一页"
          @click="handleBack"
        >
          <van-icon name="arrow-left" size="20" />
        </button>
        <h1 class="topbar-title">{{ pageTitle }}</h1>
      </div>
      <button
        type="button"
        class="font-toggle-btn touch-target"
        :aria-pressed="authStore.largeText"
        @click="handleToggleText"
      >
        {{ authStore.largeText ? '标准字' : '大字版' }}
      </button>
    </header>

    <main class="mobile-content">
      <router-view />
    </main>

    <van-tabbar
      v-if="authStore.isStaff"
      route
      fixed
      safe-area-inset-bottom
      active-color="#0f766e"
      inactive-color="#4b5563"
    >
      <van-tabbar-item replace to="/staff/tasks" icon="todo-list-o">待服务</van-tabbar-item>
      <van-tabbar-item replace to="/staff/profile" icon="user-o">我的</van-tabbar-item>
    </van-tabbar>

    <van-tabbar
      v-else
      route
      fixed
      safe-area-inset-bottom
      active-color="#0f766e"
      inactive-color="#4b5563"
    >
      <van-tabbar-item replace to="/home" icon="wap-home-o">首页</van-tabbar-item>
      <van-tabbar-item replace to="/services" icon="apps-o">服务分类</van-tabbar-item>
      <van-tabbar-item replace to="/orders" icon="orders-o">我的订单</van-tabbar-item>
      <van-tabbar-item replace to="/profile" icon="user-o">我的</van-tabbar-item>
    </van-tabbar>
  </div>
</template>

<style scoped>
.mobile-layout {
  min-block-size: 100dvh;
  display: flex;
  flex-direction: column;
  padding-bottom: calc(4.5rem + env(safe-area-inset-bottom, 0px));
}

.mobile-topbar {
  position: sticky;
  top: 0;
  z-index: 20;
  min-block-size: 54px;
  padding: 0.5rem 1rem;
  background-color: var(--elder-surface);
  border-bottom: 1px solid var(--elder-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
}

.topbar-left {
  display: flex;
  align-items: center;
  gap: 0.35rem;
}

.back-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: none;
  background: transparent;
  color: var(--elder-text-primary);
  padding: 0 0.25rem;
  cursor: pointer;
}

.topbar-title {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.font-toggle-btn {
  padding: 0.35rem 0.85rem;
  border: 1.5px solid var(--elder-brand);
  border-radius: 999px;
  background-color: var(--elder-brand-soft);
  color: var(--elder-brand);
  font-size: var(--elder-scale-body);
  font-weight: 600;
  cursor: pointer;
}

.mobile-content {
  flex: 1;
  padding: 0.9rem;
}
</style>
