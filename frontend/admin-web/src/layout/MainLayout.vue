<script setup lang="ts">
import { computed, onMounted, ref, type Component } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { resolveDefaultAdminRoute } from '@/router';
import {
  ArrowDown,
  Avatar,
  Bell,
  BellFilled,
  Calendar,
  Checked,
  Connection,
  DataAnalysis,
  Dish,
  Document,
  Expand,
  Fold,
  Key,
  List,
  Medal,
  Monitor,
  OfficeBuilding,
  Setting,
  SwitchButton,
  User,
  UserFilled,
} from '@element-plus/icons-vue';
import {
  formatDateTime,
  NotifyTypeLabelMap,
  NotifyTypeToneMap,
  type NotificationVO,
} from '@shared/index';
import {
  getUnreadCountApi,
  markAllNotificationsReadApi,
  markNotificationReadApi,
  pageNotificationsApi,
} from '@/api/notification';
import { useAuthStore } from '@/stores/auth';

interface NavMenuItem {
  path: string;
  title: string;
  iconName: string;
  group?: string;
}

const ICON_MAP: Record<string, Component> = {
  Avatar,
  BellFilled,
  Calendar,
  Checked,
  Connection,
  DataAnalysis,
  Dish,
  Document,
  List,
  Medal,
  Monitor,
  OfficeBuilding,
  User,
  UserFilled,
  Key,
  Setting,
};

const route = useRoute();
const router = useRouter();
const authStore = useAuthStore();

const isCollapsed = ref(false);

const canViewNotifications = computed(() => authStore.hasPermission('notification:view'));
const notifyDrawerVisible = ref(false);
const notifyLoading = ref(false);
const notifyFilterUnreadOnly = ref(false);
const unreadCount = ref(0);
const notifications = ref<NotificationVO[]>([]);

async function refreshUnreadCount() {
  if (!canViewNotifications.value) return;
  try {
    const res = await getUnreadCountApi();
    unreadCount.value = Number(res.data ?? 0);
  } catch {
    // 忽略顶栏角标刷新失败
  }
}

async function fetchNotifications() {
  if (!canViewNotifications.value) return;
  notifyLoading.value = true;
  try {
    const res = await pageNotificationsApi({
      pageNum: 1,
      pageSize: 30,
      isRead: notifyFilterUnreadOnly.value ? 0 : undefined,
    });
    notifications.value = res.data.records;
  } catch {
    // 统一由 http 拦截器提示
  } finally {
    notifyLoading.value = false;
  }
}

async function openNotifyDrawer() {
  notifyDrawerVisible.value = true;
  await Promise.all([refreshUnreadCount(), fetchNotifications()]);
}

async function handleToggleNotifyFilter(unreadOnly: boolean) {
  notifyFilterUnreadOnly.value = unreadOnly;
  await fetchNotifications();
}

async function handleClickNotification(item: NotificationVO) {
  try {
    if (item.isRead === 0) {
      await markNotificationReadApi(item.id);
      item.isRead = 1;
      unreadCount.value = Math.max(0, unreadCount.value - 1);
    }
    if (item.notifyType === 'EMERGENCY' && authStore.hasPermission('emergency:manage')) {
      notifyDrawerVisible.value = false;
      router.push('/emergencies');
    } else if (
      (item.notifyType === 'DISPATCH' || item.notifyType === 'ORDER') &&
      authStore.hasPermission('order:view')
    ) {
      notifyDrawerVisible.value = false;
      router.push('/orders');
    }
  } catch {
    // 统一由 http 拦截器提示
  }
}

async function handleMarkAllRead() {
  try {
    const res = await markAllNotificationsReadApi();
    unreadCount.value = 0;
    ElMessage.success(res.data > 0 ? `已将 ${res.data} 条未读消息标记为已读` : '当前没有未读消息');
    await fetchNotifications();
  } catch {
    // 统一由 http 拦截器提示
  }
}

function notifyTagType(type: string): 'primary' | 'success' | 'warning' | 'danger' | 'info' {
  return NotifyTypeToneMap[type] ?? 'info';
}

onMounted(() => {
  refreshUnreadCount();
});

const currentUser = computed(() => authStore.user);
const isAreaAdmin = computed(() => authStore.isAreaAdmin);
const roleView = computed(() => authStore.roleView);
const defaultHomePath = computed(() => resolveDefaultAdminRoute(authStore));
const boundCommunityCount = computed(() => currentUser.value?.boundCommunityIds?.length ?? 0);
const brandSubtitle = computed(() => (isAreaAdmin.value ? '区域管理后台' : '社区调度工作台'));
const homeBreadcrumbLabel = computed(() => (isAreaAdmin.value ? '区域概览' : '工作台'));
const identityBadgeText = computed(() =>
  isAreaAdmin.value
    ? `区域管理员 · ${boundCommunityCount.value} 个社区`
    : `📍 社区调度员 · ${currentUser.value?.communityName || '本社区'}`,
);
const avatarChar = computed(() => {
  const name = currentUser.value?.realName || currentUser.value?.username || '管';
  return name.slice(0, 1);
});

const authorizedMenuItems = computed<NavMenuItem[]>(() => {
  const rootRoute = router.options.routes.find((r) => r.path === '/');
  const children = rootRoute?.children ?? [];
  return children
    .filter((child) => {
      if (child.meta?.hidden) return false;
      if (child.meta?.adminOnly && !isAreaAdmin.value) return false;
      const perm = child.meta?.permission as string | undefined;
      return !perm || authStore.hasPermission(perm);
    })
    .map((child) => {
      const path = child.path.startsWith('/') ? child.path : `/${child.path}`;
      let title = (child.meta?.title as string) || child.path;
      if (path === '/system/users') {
        title = isAreaAdmin.value ? '调度员管理' : '成员管理';
      }
      return {
        path,
        title,
        iconName: (child.meta?.icon as string) || 'DataAnalysis',
        group: child.meta?.group as string | undefined,
      };
    });
});

const sidebarGroups = computed(() => {
  const items = authorizedMenuItems.value;
  const dashboardItem = items.find((item) => item.path === '/dashboard');
  const platformItem = items.find((item) => item.path === '/platform');
  const businessItems = items.filter((item) => item.group === '养老业务');
  const systemItems = items.filter((item) => item.group === '系统管理' && item.path !== '/platform');

  if (isAreaAdmin.value) {
    const governanceItems: NavMenuItem[] = [];
    if (platformItem) governanceItems.push(platformItem);
    governanceItems.push(...systemItems);

    const supervisionItems: NavMenuItem[] = [];
    if (dashboardItem) supervisionItems.push({ ...dashboardItem, title: '运营看板' });
    supervisionItems.push(...businessItems);

    return [
      { groupName: '区域治理', items: governanceItems },
      { groupName: '社区业务', items: supervisionItems },
    ].filter((grp) => grp.items.length > 0);
  }

  const workspaceItems: NavMenuItem[] = [];
  if (dashboardItem) workspaceItems.push({ ...dashboardItem, title: '社区工作台' });

  return [
    { groupName: '工作台', items: workspaceItems },
    { groupName: '本社区业务', items: [...businessItems, ...systemItems] },
  ].filter((grp) => grp.items.length > 0);
});

const currentTitle = computed(() => {
  if (route.path === '/dashboard') {
    return isAreaAdmin.value ? '区域运行概况' : '社区工作台';
  }
  if (route.path === '/system/users') {
    return isAreaAdmin.value ? '调度员管理' : '成员管理';
  }
  return (route.meta.title as string) || '运营概览';
});

const currentGroup = computed(() => {
  if (route.path === '/platform' || route.path === '/communities') {
    return isAreaAdmin.value ? '区域治理' : undefined;
  }
  if (route.path === '/dashboard') {
    return isAreaAdmin.value ? '社区业务' : '工作台';
  }
  const rawGroup = route.meta.group as string | undefined;
  if (rawGroup === '系统管理') return isAreaAdmin.value ? '区域治理' : '本社区业务';
  if (rawGroup === '养老业务') return isAreaAdmin.value ? '社区业务' : '本社区业务';
  return rawGroup;
});

async function handleCommand(cmd: string) {
  if (cmd === 'profile') {
    router.push('/profile');
    return;
  }
  if (cmd === 'logout') {
    try {
      await ElMessageBox.confirm('确定要退出当前管理后台会话吗？', '退出确认', {
        confirmButtonText: '确定退出',
        cancelButtonText: '取消',
        type: 'warning',
      });
      await authStore.logout();
      ElMessage.success('已安全退出');
      router.replace('/login');
    } catch {
      // 用户取消退出
    }
  }
}
</script>

<template>
  <div class="admin-shell" :data-role="roleView" :class="{ 'is-collapsed': isCollapsed }">
    <aside class="admin-sidebar">
      <div class="brand-bar">
        <div class="brand-logo" aria-hidden="true">颐</div>
        <div v-if="!isCollapsed" class="brand-text">
          <div class="brand-name">颐邻云</div>
          <div class="brand-sub">{{ brandSubtitle }}</div>
        </div>
      </div>

      <nav class="sidebar-nav" aria-label="主导航">
        <div v-for="(grp, idx) in sidebarGroups" :key="grp.groupName" class="nav-group" :class="{ 'is-first-group': idx === 0 }">
          <div v-if="!isCollapsed" class="nav-group-title">
            <span>{{ grp.groupName }}</span>
          </div>

          <router-link
            v-for="item in grp.items"
            :key="item.path"
            :to="item.path"
            class="nav-item"
            :title="isCollapsed ? item.title : undefined"
            :aria-current="route.path === item.path ? 'page' : undefined"
          >
            <el-icon class="nav-icon"><component :is="ICON_MAP[item.iconName] || User" /></el-icon>
            <span v-if="!isCollapsed" class="nav-label">{{ item.title }}</span>
          </router-link>
        </div>
      </nav>
    </aside>

    <div class="admin-workspace">
      <header class="admin-header">
        <div class="header-left">
          <button
            type="button"
            class="collapse-btn"
            :aria-expanded="!isCollapsed"
            :aria-label="isCollapsed ? '展开侧边栏' : '收起侧边栏'"
            @click="isCollapsed = !isCollapsed"
          >
            <el-icon :size="18">
              <Expand v-if="isCollapsed" />
              <Fold v-else />
            </el-icon>
          </button>

          <el-breadcrumb separator="/">
            <el-breadcrumb-item :to="{ path: defaultHomePath }">{{ homeBreadcrumbLabel }}</el-breadcrumb-item>
            <template v-if="route.path !== defaultHomePath">
              <el-breadcrumb-item v-if="currentGroup">{{ currentGroup }}</el-breadcrumb-item>
              <el-breadcrumb-item>{{ currentTitle }}</el-breadcrumb-item>
            </template>
          </el-breadcrumb>
        </div>

        <div class="header-right">
          <el-badge
            v-if="canViewNotifications"
            :value="unreadCount"
            :hidden="unreadCount <= 0"
            :max="99"
            class="notify-badge"
          >
            <button
              type="button"
              class="notify-trigger"
              aria-label="打开站内消息通知"
              @click="openNotifyDrawer"
            >
              <el-icon :size="18"><Bell /></el-icon>
            </button>
          </el-badge>

          <span class="role-identity-badge" :class="isAreaAdmin ? 'is-admin' : 'is-dispatcher'">
            {{ identityBadgeText }}
          </span>

          <el-dropdown trigger="click" @command="handleCommand">
            <button type="button" class="user-trigger">
              <span class="user-avatar" aria-hidden="true">{{ avatarChar }}</span>
              <span class="user-meta">
                <span class="user-name">{{ currentUser?.realName || currentUser?.username }}</span>
              </span>
              <el-icon class="arrow-icon"><ArrowDown /></el-icon>
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile" :icon="UserFilled">个人信息</el-dropdown-item>
                <el-dropdown-item divided command="logout" :icon="SwitchButton">
                  退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main class="admin-main">
        <router-view />
      </main>
    </div>

    <el-drawer
      v-model="notifyDrawerVisible"
      title="站内消息通知"
      size="420px"
      destroy-on-close
    >
      <div class="notify-drawer-head">
        <div class="notify-tabs">
          <el-button
            size="small"
            native-type="button"
            :type="!notifyFilterUnreadOnly ? 'primary' : 'default'"
            @click="handleToggleNotifyFilter(false)"
          >
            全部消息
          </el-button>
          <el-button
            size="small"
            native-type="button"
            :type="notifyFilterUnreadOnly ? 'primary' : 'default'"
            @click="handleToggleNotifyFilter(true)"
          >
            仅未读（{{ unreadCount }}）
          </el-button>
        </div>
        <el-button
          link
          type="primary"
          size="small"
          native-type="button"
          :disabled="unreadCount <= 0"
          @click="handleMarkAllRead"
        >
          全部标为已读
        </el-button>
      </div>

      <div v-loading="notifyLoading" class="notify-list">
        <el-empty v-if="notifications.length === 0" description="暂无站内消息" />
        <button
          v-for="item in notifications"
          :key="item.id"
          type="button"
          class="notify-card"
          :class="{ 'is-unread': item.isRead === 0, 'is-emergency': item.notifyType === 'EMERGENCY' }"
          @click="handleClickNotification(item)"
        >
          <div class="notify-card-top">
            <el-tag :type="notifyTagType(item.notifyType)" size="small" effect="light">
              {{ item.notifyTypeLabel || NotifyTypeLabelMap[item.notifyType] || item.notifyType }}
            </el-tag>
            <span class="notify-time">{{ formatDateTime(item.createTime) }}</span>
          </div>
          <div class="notify-title">
            <span v-if="item.isRead === 0" class="unread-dot" aria-label="未读" />
            <span>{{ item.title }}</span>
          </div>
          <div class="notify-content">{{ item.content }}</div>
        </button>
      </div>
    </el-drawer>
  </div>
</template>

<style scoped>
.admin-shell {
  display: flex;
  min-height: 100vh;
  background-color: var(--yilin-bg);
}

.admin-sidebar {
  position: sticky;
  top: 0;
  width: 220px;
  height: 100vh;
  flex-shrink: 0;
  overflow: hidden;
  background-color: var(--yilin-surface);
  border-right: 1px solid var(--yilin-border);
  display: flex;
  flex-direction: column;
  transition: width 0.2s ease;
}

.admin-shell.is-collapsed .admin-sidebar {
  width: 64px;
}

.brand-bar {
  height: 60px;
  padding: 0 16px;
  display: flex;
  align-items: center;
  gap: 10px;
  border-bottom: 1px solid var(--yilin-border);
}

.brand-logo {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: linear-gradient(135deg, #0f766e, #14b8a6);
  color: #ffffff;
  font-weight: 700;
  font-size: 16px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
}

.brand-text {
  overflow: hidden;
  white-space: nowrap;
}

.brand-name {
  font-size: 15px;
  font-weight: 700;
  color: var(--yilin-text-primary);
  line-height: 1.2;
}

.brand-sub {
  font-size: 11px;
  color: var(--yilin-text-muted);
  margin-top: 2px;
}

.sidebar-nav {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 12px 8px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.nav-group {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.nav-group.is-first-group {
  margin-top: 0;
}

.nav-group-title {
  display: flex;
  align-items: center;
  padding: 10px 12px 4px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.06em;
  color: var(--yilin-text-muted);
}

.nav-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  height: 40px;
  padding: 0 12px;
  border-radius: 8px;
  color: var(--yilin-text-secondary);
  text-decoration: none;
  font-size: 14px;
  transition: background-color 0.15s ease, color 0.15s ease;
}

.admin-shell.is-collapsed .nav-item {
  justify-content: center;
  padding: 0;
}

.nav-item:hover {
  background-color: #f3f4f6;
  color: var(--yilin-text-primary);
}

.nav-item[aria-current='page'] {
  background-color: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-weight: 600;
}

.nav-item[aria-current='page']::before {
  content: '';
  position: absolute;
  left: 0;
  top: 8px;
  bottom: 8px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background-color: var(--el-color-primary);
}

.nav-icon {
  font-size: 17px;
  flex-shrink: 0;
}

.admin-workspace {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  min-height: 100vh;
}

.admin-header {
  position: sticky;
  top: 0;
  z-index: 20;
  height: 60px;
  flex-shrink: 0;
  padding: 0 24px;
  background-color: var(--yilin-surface);
  border-bottom: 1px solid var(--yilin-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 14px;
}

.collapse-btn {
  width: 34px;
  height: 34px;
  border: 1px solid var(--yilin-border);
  border-radius: 8px;
  background: var(--yilin-surface);
  color: var(--yilin-text-secondary);
  display: grid;
  place-items: center;
  cursor: pointer;
}

.collapse-btn:hover {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary-light-5);
}

.header-right {
  display: flex;
  align-items: center;
  gap: 14px;
}

.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 4px 8px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  cursor: pointer;
}

.user-trigger:hover {
  background-color: #f3f4f6;
}

.user-avatar {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background-color: var(--el-color-primary);
  color: #ffffff;
  font-size: 14px;
  font-weight: 600;
  display: grid;
  place-items: center;
}

.user-meta {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  line-height: 1.25;
}

.user-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.arrow-icon {
  color: var(--yilin-text-muted);
  font-size: 12px;
}

.admin-main {
  flex: 1;
  min-width: 0;
  padding: 20px 24px 32px;
  box-sizing: border-box;
}

.notify-badge {
  display: inline-flex;
  align-items: center;
}

.notify-trigger {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  border: 1px solid var(--yilin-border);
  background: #ffffff;
  color: var(--yilin-text-primary);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.notify-trigger:hover {
  background-color: #f3f4f6;
}

.notify-drawer-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}

.notify-tabs {
  display: inline-flex;
  gap: 8px;
}

.notify-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.notify-card {
  width: 100%;
  text-align: left;
  padding: 12px 14px;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
  background: #ffffff;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.notify-card.is-unread {
  background-color: #f0fdfa;
  border-color: #99f6e4;
}

.notify-card.is-unread.is-emergency {
  background-color: #fef2f2;
  border-color: #fca5a5;
}

.notify-card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.notify-time {
  font-size: 12px;
  color: #64748b;
}

.notify-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 600;
  color: #0f172a;
}

.unread-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background-color: #dc2626;
  flex-shrink: 0;
}

.notify-content {
  font-size: 13px;
  line-height: 1.5;
  color: #475569;
}
</style>
