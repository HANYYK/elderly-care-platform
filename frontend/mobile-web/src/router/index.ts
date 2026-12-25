import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router';
import { showFailToast } from 'vant';
import { RoleCode } from '@shared/index';
import { registerMobileUnauthorizedHandler } from '@/api/http';
import { resetViewportScroll } from '@/composables/useMobileViewport';
import { useMobileAuthStore } from '@/stores/auth';

const ELDER_FAMILY_ROLES: RoleCode[] = [RoleCode.ELDER, RoleCode.FAMILY];
const WORKER_ROLES: RoleCode[] = [RoleCode.WORKER];

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'MobileLogin',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '账号登录', requiresAuth: false },
  },
  {
    path: '/',
    component: () => import('@/layout/MobileLayout.vue'),
    redirect: '/home',
    meta: { requiresAuth: true },
    children: [
      {
        path: 'home',
        name: 'MobileHome',
        component: () => import('@/views/HomeView.vue'),
        meta: {
          title: '安颐云养老',
          elderTitle: '安颐云养老',
          familyTitle: '家人总览',
          requiresAuth: true,
          roles: ELDER_FAMILY_ROLES,
        },
      },
      {
        path: 'services',
        name: 'MobileServices',
        component: () => import('@/views/ServicesView.vue'),
        meta: {
          title: '服务分类',
          elderTitle: '服务分类',
          familyTitle: '服务项目',
          requiresAuth: true,
          roles: ELDER_FAMILY_ROLES,
        },
      },
      {
        path: 'booking',
        name: 'MobileBooking',
        component: () => import('@/views/BookingView.vue'),
        meta: {
          title: '我要预约',
          elderTitle: '我要预约',
          familyTitle: '为家人预约',
          requiresAuth: true,
          showBack: true,
          hideTabbar: true,
          roles: ELDER_FAMILY_ROLES,
        },
      },
      {
        path: 'orders',
        name: 'MobileOrders',
        component: () => import('@/views/OrderListView.vue'),
        meta: {
          title: '我的订单',
          elderTitle: '我的订单',
          familyTitle: '服务记录',
          requiresAuth: true,
          roles: ELDER_FAMILY_ROLES,
        },
      },
      {
        path: 'orders/:id',
        name: 'MobileOrderDetail',
        component: () => import('@/views/OrderDetailView.vue'),
        meta: {
          title: '订单详情',
          elderTitle: '订单详情',
          familyTitle: '服务记录详情',
          requiresAuth: true,
          showBack: true,
          roles: ELDER_FAMILY_ROLES,
        },
      },
      {
        path: 'profile',
        name: 'MobileProfile',
        component: () => import('@/views/ProfileView.vue'),
        meta: { title: '我的', requiresAuth: true, roles: ELDER_FAMILY_ROLES },
      },
      {
        path: 'family',
        alias: 'family-bind',
        name: 'MobileFamilyBind',
        component: () => import('@/views/FamilyBindView.vue'),
        meta: {
          title: '家属绑定',
          elderTitle: '家属绑定',
          familyTitle: '我的绑定',
          requiresAuth: true,
          showBack: true,
          roles: ELDER_FAMILY_ROLES,
        },
      },
      {
        path: 'emergency',
        name: 'MobileEmergency',
        component: () => import('@/views/EmergencyView.vue'),
        meta: {
          title: '紧急求助',
          elderTitle: '紧急求助',
          familyTitle: '为家人发送求助',
          requiresAuth: true,
          showBack: true,
          hideTabbar: true,
          roles: ELDER_FAMILY_ROLES,
        },
      },
      {
        path: 'notifications',
        name: 'MobileNotifications',
        component: () => import('@/views/NotificationView.vue'),
        meta: {
          title: '消息通知',
          requiresAuth: true,
          showBack: true,
          roles: [...ELDER_FAMILY_ROLES, ...WORKER_ROLES],
        },
      },
      {
        path: 'staff/workbench',
        name: 'StaffWorkbench',
        component: () => import('@/views/staff/WorkbenchView.vue'),
        meta: { title: '工作台', requiresAuth: true, roles: WORKER_ROLES },
      },
      {
        path: 'staff/tasks',
        name: 'StaffTasks',
        component: () => import('@/views/staff/StaffTasksView.vue'),
        meta: { title: '我的待服务', requiresAuth: true, roles: WORKER_ROLES },
      },
      {
        path: 'staff/tasks/:id',
        name: 'StaffTaskDetail',
        component: () => import('@/views/staff/StaffTaskDetailView.vue'),
        meta: { title: '任务详情', requiresAuth: true, showBack: true, roles: WORKER_ROLES },
      },
      {
        path: 'staff/schedule',
        name: 'StaffSchedule',
        component: () => import('@/views/staff/StaffScheduleView.vue'),
        meta: { title: '我的排班', requiresAuth: true, roles: WORKER_ROLES },
      },
      {
        path: 'staff/messages',
        name: 'StaffMessages',
        component: () => import('@/views/NotificationView.vue'),
        meta: { title: '消息通知', requiresAuth: true, roles: WORKER_ROLES },
      },
      {
        path: 'staff/notice',
        name: 'StaffNotice',
        component: () => import('@/views/staff/StaffNoticeView.vue'),
        meta: { title: '服务须知', requiresAuth: true, showBack: true, roles: WORKER_ROLES },
      },
      {
        path: 'staff/profile',
        name: 'StaffProfile',
        component: () => import('@/views/staff/StaffProfileView.vue'),
        meta: { title: '我的', requiresAuth: true, roles: WORKER_ROLES },
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/home',
  },
];

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  scrollBehavior: () => ({ left: 0, top: 0 }),
});

registerMobileUnauthorizedHandler(() => {
  const authStore = useMobileAuthStore();
  authStore.clearSession();
  if (router.currentRoute.value.path !== '/login') {
    router.replace('/login');
  }
});

router.beforeEach(async (to) => {
  const authStore = useMobileAuthStore();
  const title = to.meta.title as string | undefined;
  document.title = title ? `${title} · 安颐云` : '安颐云 · 居家养老服务';

  if (to.path === '/login') {
    if (authStore.isAuthenticated) {
      if (!authStore.profileLoaded) {
        try {
          await authStore.fetchCurrentUser();
        } catch {
          authStore.clearSession();
          return true;
        }
      }
      if (authStore.isPortalManager) {
        await authStore.logout();
        showFailToast('请使用管理后台');
        return true;
      }
      return authStore.defaultRoutePath;
    }
    return true;
  }

  if (to.meta.requiresAuth) {
    if (!authStore.isAuthenticated) {
      return { path: '/login', query: { redirect: to.fullPath } };
    }
    if (!authStore.profileLoaded) {
      try {
        await authStore.fetchCurrentUser();
      } catch {
        authStore.clearSession();
        return { path: '/login', query: { redirect: to.fullPath } };
      }
    }
    // ADMIN 与 DISPATCHER 不进入移动端业务页，必须使用管理后台
    if (authStore.isPortalManager) {
      await authStore.logout();
      showFailToast('请使用管理后台');
      return '/login';
    }

    const allowedRoles = to.meta.roles as RoleCode[] | undefined;
    if (allowedRoles && allowedRoles.length > 0) {
      const matched = allowedRoles.some((role) => authStore.hasRole(role));
      if (!matched) {
        const target = authStore.defaultRoutePath;
        if (target !== to.path) {
          return target;
        }
        await authStore.logout();
        showFailToast('当前账号无权访问该页面，请重新登录');
        return '/login';
      }
    }
  }

  return true;
});

router.afterEach((to) => {
  const authStore = useMobileAuthStore();
  const portTitle = authStore.isFamilyPort
    ? (to.meta.familyTitle as string | undefined)
    : (to.meta.elderTitle as string | undefined);
  const title = portTitle || (to.meta.title as string | undefined);
  document.title = title ? `${title} · 安颐云` : '安颐云 · 居家养老服务';
  resetViewportScroll();
});

export default router;
