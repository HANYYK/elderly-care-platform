import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { RoleCode, type LoginRequest, type UserProfile } from '@shared/index';
import { getMeApi, loginApi, logoutApi } from '@/api/auth';
import { clearMobileToken, getMobileToken, setMobileToken } from '@/api/http';

const LARGE_TEXT_KEY = 'yilin_mobile_large_text';

export const useMobileAuthStore = defineStore('mobileAuth', () => {
  const token = ref<string>(getMobileToken());
  // 角色与用户信息仅保存在内存中，以 /auth/me 返回为准，不写入 localStorage
  const user = ref<UserProfile | null>(null);
  const profileLoaded = ref(false);
  const largeText = ref<boolean>(localStorage.getItem(LARGE_TEXT_KEY) === '1');

  const isAuthenticated = computed(() => Boolean(token.value));

  function hasRole(roleCode: RoleCode): boolean {
    const roles = user.value?.roles ?? [];
    if (roles.length > 0) {
      return roles.includes(roleCode);
    }
    return user.value?.userType === roleCode;
  }

  const isAdmin = computed(() => hasRole(RoleCode.ADMIN));
  const isDispatcher = computed(() => hasRole(RoleCode.DISPATCHER));
  const isPortalManager = computed(() => isAdmin.value || isDispatcher.value);
  const isWorker = computed(() => !isPortalManager.value && hasRole(RoleCode.WORKER));
  const isElderOrFamily = computed(
    () => !isPortalManager.value && (hasRole(RoleCode.ELDER) || hasRole(RoleCode.FAMILY)),
  );
  const defaultRoutePath = computed(() => (isWorker.value ? '/staff/tasks' : '/home'));

  function clearSession(): void {
    token.value = '';
    user.value = null;
    profileLoaded.value = false;
    clearMobileToken();
  }

  function setLargeText(enabled: boolean): void {
    largeText.value = enabled;
    localStorage.setItem(LARGE_TEXT_KEY, enabled ? '1' : '0');
  }

  function toggleLargeText(): boolean {
    const next = !largeText.value;
    setLargeText(next);
    return next;
  }

  async function login(payload: LoginRequest): Promise<UserProfile> {
    const res = await loginApi(payload);
    token.value = res.data.token;
    setMobileToken(res.data.token);
    // 登录后强制拉取 /auth/me，确保角色与权限集合完全以服务端实时返回为准
    return fetchCurrentUser();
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

  return {
    token,
    user,
    profileLoaded,
    largeText,
    isAuthenticated,
    isAdmin,
    isDispatcher,
    isPortalManager,
    isWorker,
    isElderOrFamily,
    defaultRoutePath,
    hasRole,
    clearSession,
    setLargeText,
    toggleLargeText,
    login,
    fetchCurrentUser,
    logout,
  };
});
