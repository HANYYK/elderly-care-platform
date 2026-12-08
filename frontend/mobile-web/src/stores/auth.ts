import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import type { LoginRequest, UserProfile } from '@shared/index';
import { getMeApi, loginApi, logoutApi } from '@/api/auth';
import { clearMobileToken, getMobileToken, setMobileToken } from '@/api/http';

const LARGE_TEXT_KEY = 'yilin_mobile_large_text';

export const useMobileAuthStore = defineStore('mobileAuth', () => {
  const token = ref<string>(getMobileToken());
  const user = ref<UserProfile | null>(null);
  const profileLoaded = ref(false);
  const largeText = ref<boolean>(localStorage.getItem(LARGE_TEXT_KEY) === '1');

  const isAuthenticated = computed(() => Boolean(token.value));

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

  async function login(payload: LoginRequest): Promise<void> {
    const res = await loginApi(payload);
    token.value = res.data.token;
    user.value = res.data.user;
    profileLoaded.value = true;
    setMobileToken(res.data.token);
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
    clearSession,
    setLargeText,
    toggleLargeText,
    login,
    fetchCurrentUser,
    logout,
  };
});
