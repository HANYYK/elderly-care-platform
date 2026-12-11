import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { RoleCode, type LoginRequest, type UserProfile } from '@shared/index';
import { getMeApi, loginApi, logoutApi } from '@/api/auth';
import { clearAdminToken, getAdminToken, setAdminToken } from '@/api/http';

const ADMIN_PORTAL_ROLES: string[] = [RoleCode.ADMIN, RoleCode.DISPATCHER];

export const useAuthStore = defineStore('adminAuth', () => {
  const token = ref<string>(getAdminToken());
  const user = ref<UserProfile | null>(null);
  const profileLoaded = ref(false);

  const isAuthenticated = computed(() => Boolean(token.value));
  const permissions = computed(() => user.value?.permissions ?? []);
  const roles = computed(() => user.value?.roles ?? []);
  const hasAdminPortalAccess = computed(() =>
    roles.value.some((role) => ADMIN_PORTAL_ROLES.includes(role)),
  );

  function clearSession(): void {
    token.value = '';
    user.value = null;
    profileLoaded.value = false;
    clearAdminToken();
  }

  async function login(payload: LoginRequest): Promise<void> {
    const res = await loginApi(payload);
    const { token: accessToken, user: profile } = res.data;

    const allowed = profile.roles?.some((role) => ADMIN_PORTAL_ROLES.includes(role));
    if (!allowed) {
      try {
        await logoutApi(accessToken);
      } catch {
        // 忽略端拦截吊销失败
      }
      clearSession();
      throw new Error('请使用移动端登录（仅系统管理员与社区调度员可登录管理后台）');
    }

    token.value = accessToken;
    user.value = profile;
    profileLoaded.value = true;
    setAdminToken(accessToken);
  }

  async function fetchCurrentUser(): Promise<UserProfile> {
    const res = await getMeApi();
    user.value = res.data;
    profileLoaded.value = true;
    return res.data;
  }

  async function logout(): Promise<void> {
    try {
      if (token.value) {
        await logoutApi();
      }
    } finally {
      clearSession();
    }
  }

  function hasPermission(code: string): boolean {
    if (!code) return true;
    return permissions.value.includes(code);
  }

  function hasAnyPermission(codes: string[]): boolean {
    if (!codes.length) return true;
    return codes.some((code) => permissions.value.includes(code));
  }

  return {
    token,
    user,
    profileLoaded,
    isAuthenticated,
    permissions,
    roles,
    hasAdminPortalAccess,
    clearSession,
    login,
    fetchCurrentUser,
    logout,
    hasPermission,
    hasAnyPermission,
  };
});
