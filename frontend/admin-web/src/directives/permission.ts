import type { App, DirectiveBinding } from 'vue';
import { useAuthStore } from '@/stores/auth';

const placeholderMap = new WeakMap<HTMLElement, Comment>();

function checkPermission(el: HTMLElement, binding: DirectiveBinding<string | string[]>) {
  const authStore = useAuthStore();
  const value = binding.value;
  if (!value) return;

  const allowed = Array.isArray(value)
    ? authStore.hasAnyPermission(value)
    : authStore.hasPermission(value);

  if (!allowed) {
    if (el.parentNode && !placeholderMap.has(el)) {
      const placeholder = document.createComment('permission');
      placeholderMap.set(el, placeholder);
      el.parentNode.replaceChild(placeholder, el);
    }
  } else {
    const placeholder = placeholderMap.get(el);
    if (placeholder && placeholder.parentNode) {
      placeholder.parentNode.replaceChild(el, placeholder);
      placeholderMap.delete(el);
    }
  }
}

export function registerPermissionDirective(app: App): void {
  app.directive('permission', {
    mounted: checkPermission,
    updated: checkPermission,
  });
}
