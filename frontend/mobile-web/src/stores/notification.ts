import { ref } from 'vue';
import { defineStore } from 'pinia';
import { getUnreadCountApi } from '@/api/notification';

/** 移动端全局未读通知数状态（用于 WORKER 底部导航角标与消息页同步） */
export const useMobileNotificationStore = defineStore('mobileNotification', () => {
  const unreadCount = ref(0);

  function setUnreadCount(count: number): void {
    const num = Number(count);
    unreadCount.value = Number.isFinite(num) && num > 0 ? Math.floor(num) : 0;
  }

  function decrementUnread(): void {
    unreadCount.value = Math.max(0, unreadCount.value - 1);
  }

  function resetUnread(): void {
    unreadCount.value = 0;
  }

  async function refreshUnreadCount(): Promise<number> {
    try {
      const res = await getUnreadCountApi();
      setUnreadCount(Number(res.data ?? 0));
      return unreadCount.value;
    } catch {
      return unreadCount.value;
    }
  }

  return {
    unreadCount,
    setUnreadCount,
    decrementUnread,
    resetUnread,
    refreshUnreadCount,
  };
});
