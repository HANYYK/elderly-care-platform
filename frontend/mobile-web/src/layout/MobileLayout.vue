<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useMobileAuthStore } from '@/stores/auth';
import { useMobileNotificationStore } from '@/stores/notification';
import { safeBack } from '@/utils/navigation';

const elderTabs = [
  { path: '/home', icon: 'wap-home-o', label: '首页' },
  { path: '/services', icon: 'apps-o', label: '服务分类' },
  { path: '/orders', icon: 'orders-o', label: '我的订单' },
  { path: '/profile', icon: 'user-o', label: '我的' },
];
const route = useRoute();
const content = ref<HTMLElement>();
watch(() => route.path, () => content.value?.scrollTo(0, 0), { flush: 'post' });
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
  return portTitle || (route.meta.title as string) || '安颐云';
});
const showBack = computed(() => Boolean(route.meta.showBack) && !isFamilyMainTab.value);
const hideTabbar = computed(
  () => !authStore.isWorker && Boolean(route.meta.hideTabbar) && !isFamilyMainTab.value,
);
const unreadBadge = computed<number | string | undefined>(() => {
  const count = notificationStore.unreadCount;
  if (count <= 0) return undefined;
  return count > 99 ? '99+' : count;
});

function syncUnreadBadge() {
  if (authStore.isAuthenticated) {
    notificationStore.refreshUnreadCount();
  } else {
    notificationStore.resetUnread();
  }
}

onMounted(syncUnreadBadge);

watch(
  () => [authStore.isAuthenticated, authStore.isWorker, route.path] as const,
  ([authed]) => {
    if (authed) {
      notificationStore.refreshUnreadCount();
    } else {
      notificationStore.resetUnread();
    }
  },
);

function handleBack() {
  safeBack(router, authStore.defaultRoutePath);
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
          <van-icon name="arrow-left" size="24" />
        </button>
        <h1 class="topbar-title">{{ pageTitle }}</h1>
      </div>
    </header>

    <main ref="content" class="mobile-content">
      <router-view />
    </main>

    <div class="mobile-bottom-dock" :class="{ 'elder-dock': !authStore.isWorker && !isFamilyPort && !hideTabbar }">
      <div id="mobile-actions"></div>

      <van-tabbar
        v-if="authStore.isWorker"
        route
        :fixed="false"
        :safe-area-inset-bottom="false"
        active-color="#0f5f59"
        inactive-color="#4b5563"
      >
        <van-tabbar-item replace to="/staff/workbench" icon="wap-home-o">工作台</van-tabbar-item>
        <van-tabbar-item replace to="/staff/tasks" icon="todo-list-o">任务</van-tabbar-item>
        <van-tabbar-item replace to="/staff/schedule" icon="calendar-o">排班</van-tabbar-item>
        <van-tabbar-item replace to="/staff/messages" icon="chat-o" :badge="unreadBadge">
          消息
        </van-tabbar-item>
        <van-tabbar-item replace to="/staff/profile" icon="user-o">我的</van-tabbar-item>
      </van-tabbar>

      <van-tabbar
        v-else-if="!hideTabbar && isFamilyPort"
        route
        :fixed="false"
        :safe-area-inset-bottom="false"
        active-color="#1d4ed8"
        inactive-color="#4b5563"
      >
        <van-tabbar-item replace to="/home" icon="friends-o">总览</van-tabbar-item>
        <van-tabbar-item replace to="/booking" icon="calendar-o">预约</van-tabbar-item>
        <van-tabbar-item replace to="/orders" icon="notes-o">记录</van-tabbar-item>
        <van-tabbar-item replace to="/profile" icon="user-o" :badge="unreadBadge">我的</van-tabbar-item>
      </van-tabbar>

      <nav v-else-if="!hideTabbar" class="van-tabbar elder-tabs" aria-label="老人端主导航">
        <RouterLink
          v-for="tab in elderTabs"
          :key="tab.path"
          :to="tab.path"
          replace
          class="van-tabbar-item"
          exact-active-class="van-tabbar-item--active"
        >
          <van-icon :name="tab.icon" :badge="tab.path === '/profile' ? unreadBadge : undefined"
            class="van-tabbar-item__icon" aria-hidden="true" />
          <span>{{ tab.label }}</span>
        </RouterLink>
      </nav>
    </div>
  </div>
</template>

<style scoped>
.mobile-layout {
  /* 仅中间主内容区滚动，顶栏与底栏各自独立占据空间并精确吸收安全区 */
  block-size: 100vh;
  block-size: 100dvh;
  block-size: var(--app-height, 100dvh);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding-inline: env(safe-area-inset-left, 0px) env(safe-area-inset-right, 0px);
  background: var(--elder-surface);
}

.mobile-bottom-dock {
  flex: none;
  background: var(--elder-surface);
  padding-bottom: max(10px, env(safe-area-inset-bottom, 0px));
}

/* 安全区作为链接内部留白，整列都能接收点击。 */
.mobile-bottom-dock.elder-dock {
  position: relative;
  z-index: 1;
  padding-bottom: 0;
}

.elder-tabs {
  --dock-inset: max(10px, env(safe-area-inset-bottom, 0px));
  height: calc(var(--van-tabbar-height) + var(--dock-inset));
  border-top: 1px solid var(--elder-border);
}

.mobile-layout .elder-tabs .van-tabbar-item {
  padding-bottom: var(--dock-inset);
  text-decoration: none;
  color: #4b5563;
}

.mobile-layout .elder-tabs .van-tabbar-item--active {
  color: #0f5f59;
}

#mobile-actions,
.mobile-layout :deep(.van-tabbar) {
  flex: none;
}

.mobile-layout :deep(.van-tabbar-item) {
  min-width: 0;
  cursor: pointer;
  touch-action: manipulation;
}

.mobile-topbar {
  flex: none;
  min-block-size: calc(var(--elder-touch-min) + 0.75rem);
  padding: max(0.5rem, env(safe-area-inset-top, 0px)) 0.75rem 0.5rem 1rem;
  background-color: var(--elder-surface);
  border-bottom: 1px solid var(--elder-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

@supports (backdrop-filter: blur(12px)) or (-webkit-backdrop-filter: blur(12px)) {
  .mobile-topbar {
    background-color: var(--elder-bar-glass);
    backdrop-filter: blur(12px);
    -webkit-backdrop-filter: blur(12px);
  }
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
  flex: 1 1 0;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  overscroll-behavior-y: contain;
  -webkit-overflow-scrolling: touch;
  scroll-padding-top: 16px;
  scroll-padding-bottom: 96px;
  background: var(--elder-bg);
  padding: var(--mobile-content-pad, 0.9rem);
}
</style>
