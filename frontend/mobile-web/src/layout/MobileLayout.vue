<script setup lang="ts">
import { computed, onMounted, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useMobileAuthStore } from '@/stores/auth';
import { useMobileNotificationStore } from '@/stores/notification';

const route = useRoute();
const router = useRouter();
const authStore = useMobileAuthStore();
const notificationStore = useMobileNotificationStore();

const isFamilyPort = computed(() => authStore.isFamilyPort);
const isFamilyMainTab = computed(
  () => isFamilyPort.value && ['/home', '/booking', '/orders', '/profile'].includes(route.path),
);

const pageTitle = computed(() => {
  const portTitle = isFamilyPort.value
    ? (route.meta.familyTitle as string | undefined)
    : (route.meta.elderTitle as string | undefined);
  return portTitle || (route.meta.title as string) || '颐邻云';
});
const showBack = computed(() => Boolean(route.meta.showBack) && !isFamilyMainTab.value);
const hideTabbar = computed(
  () => !authStore.isWorker && Boolean(route.meta.hideTabbar) && !isFamilyMainTab.value,
);
const workerMessageBadge = computed<number | string | undefined>(() => {
  const count = notificationStore.unreadCount;
  if (count <= 0) return undefined;
  return count > 99 ? '99+' : count;
});

function syncWorkerUnreadBadge() {
  if (authStore.isAuthenticated && authStore.isWorker) {
    notificationStore.refreshUnreadCount();
  } else {
    notificationStore.resetUnread();
  }
}

onMounted(syncWorkerUnreadBadge);

watch(
  () => [authStore.isAuthenticated, authStore.isWorker, route.path] as const,
  ([authed, isWorker]) => {
    if (authed && isWorker) {
      notificationStore.refreshUnreadCount();
    } else if (!authed || !isWorker) {
      notificationStore.resetUnread();
    }
  },
);

function handleBack() {
  if (window.history.length > 1) {
    router.back();
  } else {
    router.replace(authStore.defaultRoutePath);
  }
}
</script>

<template>
  <div class="mobile-layout" :class="{ 'no-tabbar': hideTabbar }">
    <header class="mobile-topbar">
      <div class="topbar-left">
        <button
          v-if="showBack"
          type="button"
          class="back-btn touch-target"
          aria-label="返回上一页"
          @click="handleBack"
        >
          <van-icon name="arrow-left" size="24" />
        </button>
        <h1 class="topbar-title">{{ pageTitle }}</h1>
      </div>
    </header>

    <main class="mobile-content">
      <router-view />
    </main>

    <van-tabbar
      v-if="authStore.isWorker"
      route
      fixed
      safe-area-inset-bottom
      active-color="#0f5f59"
      inactive-color="#4b5563"
    >
      <van-tabbar-item replace to="/staff/tasks" icon="todo-list-o">待服务</van-tabbar-item>
      <van-tabbar-item replace to="/staff/schedule" icon="calendar-o">排班</van-tabbar-item>
      <van-tabbar-item replace to="/staff/messages" icon="chat-o" :badge="workerMessageBadge">
        消息
      </van-tabbar-item>
      <van-tabbar-item replace to="/staff/profile" icon="user-o">我的</van-tabbar-item>
    </van-tabbar>

    <van-tabbar
      v-else-if="!hideTabbar && isFamilyPort"
      route
      fixed
      safe-area-inset-bottom
      active-color="#0f5f59"
      inactive-color="#4b5563"
    >
      <van-tabbar-item replace to="/home" icon="friends-o">总览</van-tabbar-item>
      <van-tabbar-item replace to="/booking" icon="calendar-o">预约</van-tabbar-item>
      <van-tabbar-item replace to="/orders" icon="notes-o">记录</van-tabbar-item>
      <van-tabbar-item replace to="/profile" icon="user-o">我的</van-tabbar-item>
    </van-tabbar>

    <van-tabbar
      v-else-if="!hideTabbar"
      route
      fixed
      safe-area-inset-bottom
      active-color="#0f5f59"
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
  padding-bottom: calc(var(--van-tabbar-height) + 0.75rem + env(safe-area-inset-bottom, 0px));
}

.mobile-layout.no-tabbar {
  padding-bottom: calc(1rem + env(safe-area-inset-bottom, 0px));
}

.mobile-topbar {
  position: sticky;
  top: 0;
  z-index: 20;
  min-block-size: calc(var(--elder-touch-min) + 1rem);
  padding: 0.5rem 0.75rem 0.5rem 1rem;
  background-color: var(--elder-surface);
  border-bottom: 1px solid var(--elder-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.topbar-left {
  display: flex;
  align-items: center;
  gap: 0.25rem;
  min-inline-size: 0;
  flex: 1;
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
  line-height: 1.3;
  min-inline-size: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mobile-content {
  flex: 1;
  padding: 0.9rem;
}
</style>
