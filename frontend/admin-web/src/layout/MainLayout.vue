<script setup lang="ts">
import { computed, onMounted, ref, type Component } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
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
  OfficeBuilding,
  Setting,
  SwitchButton,
  User,
  UserFilled,
} from '@element-plus/icons-vue';
import { NotifyTypeLabelMap, RoleLabelMap, type NotificationVO } from '@shared/index';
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
  User,
  UserFilled,
  Key,
  Setting,
};

const route = useRoute();
const router = useRouter();
const authStore = useAuthStore();

const isCollapsed = ref(false);
const profileDialogVisible = ref(false);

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
  if (item.isRead === 0) {
    await markNotificationReadApi(item.id);
    item.isRead = 1;
    unreadCount.value = Math.max(0, unreadCount.value - 1);
  }
  if (item.notifyType === 'EMERGENCY' && authStore.hasPermission('emergency:manage')) {
    notifyDrawerVisible.value = false;
    router.push('/emergencies');
  } else if (item.notifyType === 'DISPATCH' && authStore.hasPermission('order:execute')) {
    notifyDrawerVisible.value = false;
    router.push('/my-tasks');
  } else if (item.notifyType === 'ORDER' && authStore.hasPermission('order:view')) {
    notifyDrawerVisible.value = false;
    router.push('/orders');
  }
}

async function handleMarkAllRead() {
  const res = await markAllNotificationsReadApi();
  unreadCount.value = 0;
  ElMessage.success(res.data > 0 ? `已将 ${res.data} 条未读消息标记为已读` : '当前没有未读消息');
  await fetchNotifications();
}

function notifyTagType(type: string): 'danger' | 'warning' | 'primary' | 'info' {
  if (type === 'EMERGENCY') return 'danger';
  if (type === 'DISPATCH') return 'warning';
  if (type === 'ORDER') return 'primary';
  return 'info';
}

onMounted(() => {
  refreshUnreadCount();
});

const currentUser = computed(() => authStore.user);
const primaryRoleLabel = computed(() => {
  const firstRole = currentUser.value?.roles?.[0];
  return firstRole ? RoleLabelMap[firstRole] ?? firstRole : '工作人员';
});
const avatarChar = computed(() => {
  const name = currentUser.value?.realName || currentUser.value?.username || '管';
  return name.slice(0, 1);
});

const authorizedMenuItems = computed<NavMenuItem[]>(() => {
  const rootRoute = router.options.routes.find((r) => r.path === '/');
  const children = rootRoute?.children ?? [];
  return children
    .filter((child) => {
      const perm = child.meta?.permission as string | undefined;
      return !perm || authStore.hasPermission(perm);
    })
    .map((child) => ({
      path: child.path.startsWith('/') ? child.path : `/${child.path}`,
      title: (child.meta?.title as string) || child.path,
      iconName: (child.meta?.icon as string) || 'DataAnalysis',
      group: child.meta?.group as string | undefined,
    }));
});

const topLevelMenus = computed(() => authorizedMenuItems.value.filter((item) => !item.group));

const groupedMenus = computed(() => {
  const groups = new Map<string, NavMenuItem[]>();
  for (const item of authorizedMenuItems.value) {
    if (!item.group) continue;
    const list = groups.get(item.group) ?? [];
    list.push(item);
    groups.set(item.group, list);
  }
  return Array.from(groups.entries()).map(([groupName, items]) => ({ groupName, items }));
});

const currentTitle = computed(() => (route.meta.title as string) || '运营概览');
const currentGroup = computed(() => route.meta.group as string | undefined);

async function handleCommand(cmd: string) {
  if (cmd === 'profile') {
    profileDialogVisible.value = true;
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
  <div class="admin-shell" :class="{ 'is-collapsed': isCollapsed }">
    <aside class="admin-sidebar">
      <div class="brand-bar">
        <div class="brand-logo" aria-hidden="true">颐</div>
        <div v-if="!isCollapsed" class="brand-text">
          <div class="brand-name">颐邻云</div>
          <div class="brand-sub">社区养老服务平台</div>
        </div>
      </div>

      <nav class="sidebar-nav" aria-label="主导航">
        <router-link
          v-for="item in topLevelMenus"
          :key="item.path"
          :to="item.path"
          class="nav-item"
          :aria-current="route.path === item.path ? 'page' : undefined"
        >
          <el-icon class="nav-icon"><component :is="ICON_MAP[item.iconName] || DataAnalysis" /></el-icon>
          <span v-if="!isCollapsed" class="nav-label">{{ item.title }}</span>
        </router-link>

        <div v-for="grp in groupedMenus" :key="grp.groupName" class="nav-group">
          <div v-if="!isCollapsed" class="nav-group-title">
            <el-icon class="group-icon"><Setting /></el-icon>
            <span>{{ grp.groupName }}</span>
          </div>

          <router-link
            v-for="item in grp.items"
            :key="item.path"
            :to="item.path"
            class="nav-item"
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
            <el-breadcrumb-item :to="{ path: '/dashboard' }">首页</el-breadcrumb-item>
            <el-breadcrumb-item v-if="currentGroup">{{ currentGroup }}</el-breadcrumb-item>
            <el-breadcrumb-item>{{ currentTitle }}</el-breadcrumb-item>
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

          <el-tag size="small" effect="plain" type="success" class="community-pill">
            <el-icon><OfficeBuilding /></el-icon>
            <span>{{ currentUser?.communityName || '全平台' }}</span>
          </el-tag>

          <el-dropdown trigger="click" @command="handleCommand">
            <button type="button" class="user-trigger">
              <span class="user-avatar" aria-hidden="true">{{ avatarChar }}</span>
              <span class="user-meta">
                <span class="user-name">{{ currentUser?.realName || currentUser?.username }}</span>
                <span class="user-role">{{ primaryRoleLabel }}</span>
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

    <el-dialog v-model="profileDialogVisible" title="当前登录用户信息" width="440px">
      <el-descriptions :column="1" border>
        <el-descriptions-item label="登录账号">{{ currentUser?.username }}</el-descriptions-item>
        <el-descriptions-item label="姓名">{{ currentUser?.realName }}</el-descriptions-item>
        <el-descriptions-item label="联系电话">{{ currentUser?.phone || '-' }}</el-descriptions-item>
        <el-descriptions-item label="所属社区">{{ currentUser?.communityName || '全平台' }}</el-descriptions-item>
        <el-descriptions-item label="拥有角色">
          <el-tag
            v-for="r in currentUser?.roles || []"
            :key="r"
            size="small"
            style="margin-right: 6px"
          >
            {{ RoleLabelMap[r] ?? r }}
          </el-tag>
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>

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
            <span class="notify-time">{{ item.createTime }}</span>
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
  width: 220px;
  flex-shrink: 0;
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

.nav-group-title {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 12px 4px;
  font-size: 12px;
  font-weight: 600;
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
}

.admin-header {
  height: 60px;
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

.community-pill :deep(.el-tag__content) {
  display: inline-flex;
  align-items: center;
  gap: 4px;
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

.user-role {
  font-size: 11px;
  color: var(--yilin-text-muted);
}

.arrow-icon {
  color: var(--yilin-text-muted);
  font-size: 12px;
}

.admin-main {
  flex: 1;
  padding: 20px 24px;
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
