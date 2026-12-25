import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { RoleCode, type LoginRequest, type UserProfile } from '@shared/index';
import { getMeApi, loginApi, logoutApi } from '@/api/auth';
import { clearMobileToken, getMobileToken, setMobileToken } from '@/api/http';

export type MobilePort = 'elder' | 'family' | 'worker';

export const useMobileAuthStore = defineStore('mobileAuth', () => {
  const token = ref<string>(getMobileToken());
  // 角色与用户信息仅保存在内存中，以 /auth/me 返回为准，不写入 localStorage
  const user = ref<UserProfile | null>(null);
  const profileLoaded = ref(false);

  const isAuthenticated = computed(() => Boolean(token.value));

  function hasRole(roleCode: RoleCode): boolean {
    const roles = user.value?.roles ?? [];
    if (roles.length > 0) {
      return roles.includes(roleCode);
    }
    return user.value?.userType === roleCode;
  }

  const isAreaAdmin = computed(() => hasRole(RoleCode.AREA_ADMIN));
  const isDispatcher = computed(() => hasRole(RoleCode.DISPATCHER));
  const isPortalManager = computed(() => isAreaAdmin.value || isDispatcher.value);
  const isWorker = computed(() => !isPortalManager.value && hasRole(RoleCode.WORKER));
  /** 家属端口判定：以 roles 集合含 FAMILY 为准（多角色 ELDER+FAMILY 亦优先按家属视角呈现） */
  const isFamilyPort = computed(
    () => !isPortalManager.value && !isWorker.value && hasRole(RoleCode.FAMILY),
  );
  const port = computed<MobilePort>(() => (isWorker.value ? 'worker' : isFamilyPort.value ? 'family' : 'elder'));
  const isElderOrFamily = computed(
    () => !isPortalManager.value && (hasRole(RoleCode.ELDER) || hasRole(RoleCode.FAMILY)),
  );
  const defaultRoutePath = computed(() => (isWorker.value ? '/staff/workbench' : '/home'));

  /** 将端口标记同步到 html 根节点，使 teleport 到 body 的 Vant 弹窗/Toast 与系统栏色彩同步生效 */
  function syncDocumentPort(): void {
    if (typeof document !== 'undefined') {
      document.documentElement.dataset.port = port.value;
      const metaTheme = document.querySelector('meta[name="theme-color"]');
      if (metaTheme) {
        metaTheme.setAttribute('content', '#ffffff');
      }
    }
  }

  syncDocumentPort();

  function clearSession(): void {
    token.value = '';
    user.value = null;
    profileLoaded.value = false;
    clearMobileToken();
    syncDocumentPort();
  }

  async function login(payload: LoginRequest): Promise<UserProfile> {
    const res = await loginApi(payload);
    token.value = res.data.token;
    setMobileToken(res.data.token);
    // 登录后强制拉取 /auth/me，失败时立即回滚已写入的本地登录态
    try {
      return await fetchCurrentUser();
    } catch (err) {
      clearSession();
      throw err;
    }
  }

  async function fetchCurrentUser(): Promise<UserProfile> {
    const res = await getMeApi();
    user.value = res.data;
    profileLoaded.value = true;
    syncDocumentPort();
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
    isAuthenticated,
    isAreaAdmin,
    isDispatcher,
    isPortalManager,
    isWorker,
    isFamilyPort,
    port,
    isElderOrFamily,
    defaultRoutePath,
    hasRole,
    syncDocumentPort,
    clearSession,
    login,
    fetchCurrentUser,
    logout,
  };
});
