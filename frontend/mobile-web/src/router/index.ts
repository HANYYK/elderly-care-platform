import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router';
import { registerMobileUnauthorizedHandler } from '@/api/http';
import { useMobileAuthStore } from '@/stores/auth';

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
        meta: { title: '颐邻云养老', requiresAuth: true },
      },
      {
        path: 'services',
        name: 'MobileServices',
        component: () => import('@/views/ServicesView.vue'),
        meta: { title: '服务分类', requiresAuth: true },
      },
      {
        path: 'booking',
        name: 'MobileBooking',
        component: () => import('@/views/BookingView.vue'),
        meta: { title: '服务预约', requiresAuth: true, showBack: true },
      },
      {
        path: 'orders',
        name: 'MobileOrders',
        component: () => import('@/views/OrderListView.vue'),
        meta: { title: '我的订单', requiresAuth: true },
      },
      {
        path: 'orders/:id',
        name: 'MobileOrderDetail',
        component: () => import('@/views/OrderDetailView.vue'),
        meta: { title: '订单详情', requiresAuth: true, showBack: true },
      },
      {
        path: 'profile',
        name: 'MobileProfile',
        component: () => import('@/views/ProfileView.vue'),
        meta: { title: '个人中心', requiresAuth: true },
      },
      {
        path: 'family',
        name: 'MobileFamilyBind',
        component: () => import('@/views/FamilyBindView.vue'),
        meta: { title: '家属绑定', requiresAuth: true, showBack: true },
      },
      {
        path: 'emergency',
        name: 'MobileEmergency',
        component: () => import('@/views/EmergencyView.vue'),
        meta: { title: '紧急求助上报', requiresAuth: true, showBack: true },
      },
      {
        path: 'notifications',
        name: 'MobileNotifications',
        component: () => import('@/views/NotificationView.vue'),
        meta: { title: '消息通知', requiresAuth: true, showBack: true },
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/home',
  },
];

const router = createRouter({
  history: createWebHistory(),
  routes,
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
  document.title = title ? `${title} · 颐邻云` : '颐邻云 · 居家养老服务';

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
      return '/home';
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
  }

  return true;
});

export default router;
