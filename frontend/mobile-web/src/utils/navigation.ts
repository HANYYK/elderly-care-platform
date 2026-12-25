import type { Router } from 'vue-router';

/**
 * 站内安全返回：仅当存在 Vue Router 应用内上一页历史时回退，
 * 避免用户从微信/短信/新标签直达子页时点击返回跳出系统。
 */
export function safeBack(router: Router, fallbackPath: string): void {
  if (typeof window !== 'undefined') {
    const state = window.history.state as { back?: string | null } | null;
    if (state?.back) {
      router.back();
      return;
    }
  }
  void router.replace(fallbackPath);
}
