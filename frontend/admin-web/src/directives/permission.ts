import type { App, DirectiveBinding } from 'vue';
import { useAuthStore } from '@/stores/auth';

function checkPermission(el: HTMLElement, binding: DirectiveBinding<string | string[]>) {
  const authStore = useAuthStore();
  const value = binding.value;
  if (!value) return;

  const allowed = Array.isArray(value)
    ? authStore.hasAnyPermission(value)
    : authStore.hasPermission(value);

  if (!allowed && el.parentNode) {
    el.parentNode.removeChild(el);
  }
}

export function registerPermissionDirective(app: App): void {
  app.directive('permission', {
    mounted: checkPermission,
    updated: checkPermission,
  });
}
