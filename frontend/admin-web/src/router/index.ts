import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router';
import { ElMessage } from 'element-plus';
import { registerUnauthorizedHandler } from '@/api/http';
import { useAuthStore } from '@/stores/auth';

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登录管理后台', requiresAuth: false },
  },
  {
    path: '/register',
    name: 'Register',
    component: () => import('@/views/RegisterView.vue'),
    meta: { title: '注册区域管理员', requiresAuth: false },
  },
  {
    path: '/',
    component: () => import('@/layout/MainLayout.vue'),
    meta: { requiresAuth: true },
    children: [
      {
        path: 'platform',
        name: 'PlatformOverview',
        component: () => import('@/views/PlatformOverviewView.vue'),
        meta: {
          title: '区域概览',
          permission: 'dashboard:view',
          icon: 'Monitor',
          group: '系统管理',
          adminOnly: true,
          requiresAuth: true,
        },
      },
      {
        path: 'communities',
        name: 'MyCommunities',
        component: () => import('@/views/community/MyCommunitiesView.vue'),
        meta: {
          title: '我的社区',
          icon: 'OfficeBuilding',
          group: '系统管理',
          adminOnly: true,
          requiresAuth: true,
        },
      },
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/DashboardView.vue'),
        meta: { title: '运营概览', permission: 'dashboard:view', icon: 'DataAnalysis', requiresAuth: true },
      },
      {
        path: 'elders',
        name: 'ElderList',
        component: () => import('@/views/elder/ElderListView.vue'),
        meta: {
          title: '老人档案',
          permission: 'elder:profile:list',
          icon: 'User',
          group: '养老业务',
          requiresAuth: true,
        },
      },
      {
        path: 'elders/bindings',
        name: 'FamilyBindReview',
        component: () => import('@/views/elder/FamilyBindReviewView.vue'),
        meta: {
          title: '家属绑定审核',
          permission: 'elder:family:review',
          icon: 'Connection',
          group: '养老业务',
          requiresAuth: true,
        },
      },
      {
        path: 'elders/assessments',
        name: 'ElderAssessment',
        component: () => import('@/views/elder/AssessmentView.vue'),
        meta: {
          title: '需求辅助评估',
          permission: 'elder:assessment:view',
          icon: 'Checked',
          group: '养老业务',
          requiresAuth: true,
        },
      },
      {
        path: 'services',
        name: 'ServiceItemList',
        component: () => import('@/views/service/ServiceItemView.vue'),
        meta: {
          title: '服务项目',
          permission: 'service:item:list',
          icon: 'Dish',
          group: '养老业务',
          requiresAuth: true,
        },
      },
      {
        path: 'staff',
        name: 'StaffList',
        component: () => import('@/views/staff/StaffListView.vue'),
        meta: {
          title: '服务人员',
          permission: 'staff:profile:list',
          icon: 'Avatar',
          group: '养老业务',
          requiresAuth: true,
        },
      },
      {
        path: 'staff/skills',
        name: 'SkillManage',
        component: () => import('@/views/staff/SkillManageView.vue'),
        meta: {
          title: '技能字典',
          permission: 'staff:profile:list',
          icon: 'Medal',
          group: '养老业务',
          requiresAuth: true,
        },
      },
      {
        path: 'staff/schedules',
        name: 'StaffSchedule',
        component: () => import('@/views/staff/ScheduleView.vue'),
        meta: {
          title: '排班管理',
          permission: 'staff:schedule:list',
          icon: 'Calendar',
          group: '养老业务',
          requiresAuth: true,
        },
      },
      {
        path: 'orders',
        name: 'OrderList',
        component: () => import('@/views/order/OrderListView.vue'),
        meta: {
          title: '服务订单',
          permission: 'order:view',
          icon: 'Document',
          group: '养老业务',
          requiresAuth: true,
        },
      },
      {
        path: 'emergencies',
        name: 'EmergencyList',
        component: () => import('@/views/emergency/EmergencyListView.vue'),
        meta: {
          title: '应急事件处置',
          permission: 'emergency:manage',
          icon: 'BellFilled',
          group: '养老业务',
          requiresAuth: true,
        },
      },
      {
        path: 'system/users',
        name: 'SystemUsers',
        component: () => import('@/views/system/UserManageView.vue'),
        meta: {
          title: '用户管理',
          permission: 'system:user:list',
          icon: 'UserFilled',
          group: '系统管理',
          requiresAuth: true,
        },
      },
      {
        path: 'system/roles',
        name: 'SystemRoles',
        component: () => import('@/views/system/RoleManageView.vue'),
        meta: {
          title: '角色权限',
          permission: 'system:role:assign',
          icon: 'Key',
          group: '系统管理',
          requiresAuth: true,
        },
      },
      {
        path: 'system/logs',
        name: 'SystemLogs',
        component: () => import('@/views/system/OperationLogView.vue'),
        meta: {
          title: '操作日志',
          permission: 'system:log:list',
          icon: 'Document',
          group: '系统管理',
          requiresAuth: true,
        },
      },
      {
        path: 'profile',
        name: 'Profile',
        component: () => import('@/views/system/ProfileView.vue'),
        meta: {
          title: '个人中心',
          requiresAuth: true,
          hidden: true,
        },
      },
    ],
  },
  {
    path: '/403',
    name: 'Forbidden',
    component: () => import('@/views/ForbiddenView.vue'),
    meta: { title: '暂无权限', requiresAuth: false },
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { title: '页面不存在', requiresAuth: false },
  },
];

export function resolveDefaultAdminRoute(authStore: ReturnType<typeof useAuthStore>): string {
  // 按账号角色决定默认落地页：AREA_ADMIN 进入区域总览，DISPATCHER 进入社区工作台
  if (authStore.hasPermission('dashboard:view')) {
    return authStore.isAreaAdmin ? '/platform' : '/dashboard';
  }
  const rootRoute = routes.find((r) => r.path === '/');
  const children = rootRoute?.children ?? [];
  for (const child of children) {
    if (child.meta?.hidden) continue;
    if (child.meta?.adminOnly && !authStore.isAreaAdmin) continue;
    const perm = child.meta?.permission as string | undefined;
    if (!perm || authStore.hasPermission(perm)) {
      return child.path.startsWith('/') ? child.path : `/${child.path}`;
    }
  }
  return '/403';
}

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
});

registerUnauthorizedHandler(() => {
  const authStore = useAuthStore();
  authStore.clearSession();
  if (router.currentRoute.value.path !== '/login') {
    router.replace({
      path: '/login',
      query: { redirect: router.currentRoute.value.fullPath },
    });
  }
});

function updateDocumentTitle(toPath: string, rawTitle: string | undefined, authStore: ReturnType<typeof useAuthStore>) {
  const brandSuffix =
    authStore.isAuthenticated && authStore.profileLoaded
      ? authStore.isAreaAdmin
        ? '颐邻云 · 区域管理后台'
        : '颐邻云 · 社区调度工作台'
      : '颐邻云管理后台';

  let pageTitle = rawTitle;
  if (toPath === '/dashboard' && authStore.profileLoaded) {
    pageTitle = authStore.isAreaAdmin ? '区域运行概况' : '社区工作台';
  } else if (toPath === '/system/users' && authStore.profileLoaded) {
    pageTitle = authStore.isAreaAdmin ? '调度员管理' : '成员管理';
  }
  document.title = pageTitle ? `${pageTitle} · ${brandSuffix}` : '颐邻云 · 社区养老服务管理平台';
}

router.beforeEach(async (to) => {
  const authStore = useAuthStore();
  updateDocumentTitle(to.path, to.meta.title as string | undefined, authStore);

  if (to.path === '/login' || to.path === '/register') {
    if (authStore.isAuthenticated) {
      if (!authStore.profileLoaded) {
        try {
          await authStore.fetchCurrentUser();
        } catch {
          authStore.clearSession();
          return true;
        }
      }
      if (authStore.hasAdminPortalAccess) {
        return resolveDefaultAdminRoute(authStore);
      }
      await authStore.logout();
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

    if (!authStore.hasAdminPortalAccess) {
      await authStore.logout();
      ElMessage.warning('仅区域管理员与社区调度员可进入管理后台');
      return '/login';
    }

    updateDocumentTitle(to.path, to.meta.title as string | undefined, authStore);

    if (to.path === '/') {
      return resolveDefaultAdminRoute(authStore);
    }

    if (to.meta.adminOnly && !authStore.isAreaAdmin) {
      ElMessage.warning('该功能仅区域管理员可用');
      return '/dashboard';
    }

    const requiredPermission = to.meta.permission as string | undefined;
    if (requiredPermission && !authStore.hasPermission(requiredPermission)) {
      const isSystemRoute =
        to.path.startsWith('/system') || to.meta.group === '系统管理' || Boolean(to.meta.adminOnly);
      if (isSystemRoute && !authStore.isAreaAdmin) {
        ElMessage.warning('该功能仅区域管理员可用');
        return { path: '/403', query: { reason: 'admin_only' } };
      }
      return '/403';
    }
  }

  return true;
});

export default router;
