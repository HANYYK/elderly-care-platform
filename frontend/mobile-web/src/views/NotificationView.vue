<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { showSuccessToast } from 'vant';
import { NotifyTypeLabelMap, formatDateTime, type NotificationVO } from '@shared/index';
import { useMobileNotificationStore } from '@/stores/notification';
import {
  getUnreadCountApi,
  markAllNotificationsReadApi,
  markNotificationReadApi,
  pageNotificationsApi,
} from '@/api/notification';

const notificationStore = useMobileNotificationStore();
const loading = ref(false);
const refreshing = ref(false);
const unreadOnly = ref(false);
const unreadCount = ref(0);
const list = ref<NotificationVO[]>([]);

async function loadData(silent = false) {
  if (!silent) {
    loading.value = true;
  }
  try {
    const [countRes, listRes] = await Promise.all([
      getUnreadCountApi(),
      pageNotificationsApi({
        pageNum: 1,
        pageSize: 30,
        isRead: unreadOnly.value ? 0 : undefined,
      }),
    ]);
    unreadCount.value = Number(countRes.data ?? 0);
    notificationStore.setUnreadCount(unreadCount.value);
    list.value = listRes.data.records;
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
    refreshing.value = false;
  }
}

async function handlePullRefresh() {
  await loadData(true);
}

async function handleSwitchFilter(onlyUnread: boolean) {
  unreadOnly.value = onlyUnread;
  await loadData();
}

async function handleReadItem(item: NotificationVO) {
  if (item.isRead === 1) return;
  try {
    await markNotificationReadApi(item.id);
    item.isRead = 1;
    unreadCount.value = Math.max(0, unreadCount.value - 1);
    notificationStore.setUnreadCount(unreadCount.value);
    showSuccessToast('已标记为已读');
  } catch {
    // 统一由拦截器提示
  }
}

async function handleMarkAllRead() {
  if (unreadCount.value <= 0) return;
  try {
    const res = await markAllNotificationsReadApi();
    notificationStore.setUnreadCount(0);
    showSuccessToast(res.data > 0 ? `已将 ${res.data} 条消息标为已读` : '暂无未读消息');
    await loadData();
  } catch {
    // 统一由拦截器提示
  }
}

function tagType(type: string): 'danger' | 'warning' | 'primary' | 'default' {
  if (type === 'EMERGENCY') return 'danger';
  if (type === 'DISPATCH') return 'warning';
  if (type === 'ORDER') return 'primary';
  return 'default';
}

onMounted(loadData);
</script>

<template>
  <van-pull-refresh v-model="refreshing" @refresh="handlePullRefresh">
    <div class="notify-page">
    <section class="elder-card toolbar-card">
      <div class="toolbar-head">
        <span class="toolbar-label">消息筛选</span>
        <button
          type="button"
          class="mark-all-btn touch-target"
          :disabled="unreadCount <= 0"
          @click="handleMarkAllRead"
        >
          全部已读
        </button>
      </div>
      <div class="filter-row">
        <button
          type="button"
          class="filter-btn touch-target"
          :class="{ active: !unreadOnly }"
          @click="handleSwitchFilter(false)"
        >
          全部消息
        </button>
        <button
          type="button"
          class="filter-btn touch-target"
          :class="{ active: unreadOnly }"
          @click="handleSwitchFilter(true)"
        >
          仅未读（{{ unreadCount }}）
        </button>
      </div>
    </section>

    <van-skeleton title :row="5" :loading="loading">
      <div v-if="list.length === 0" class="elder-card empty-box">
        <van-empty description="暂无消息">
          <template #image>
            <svg viewBox="0 0 120 100" width="96" height="80" fill="none" aria-hidden="true">
              <circle cx="60" cy="50" r="38" fill="#e7f1f0" />
              <path
                d="M42 56C42 46 49 38 60 38C71 38 78 46 78 56V63L82 68H38L42 63V56Z"
                fill="#ffffff"
                stroke="#0f766e"
                stroke-width="2.5"
                stroke-linejoin="round"
              />
              <path d="M54 71C55.5 73.5 57.6 75 60 75C62.4 75 64.5 73.5 66 71" stroke="#0f766e" stroke-width="2.5" stroke-linecap="round" />
            </svg>
          </template>
        </van-empty>
      </div>

      <div v-else class="msg-list">
        <article
          v-for="item in list"
          :key="item.id"
          class="elder-card msg-card"
          :class="{ unread: item.isRead === 0 }"
        >
          <div class="msg-head">
            <van-tag :type="tagType(item.notifyType)" size="medium">
              {{ item.notifyTypeLabel || NotifyTypeLabelMap[item.notifyType] || item.notifyType }}
            </van-tag>
            <span class="msg-status" :class="{ 'status-unread': item.isRead === 0 }">
              {{ item.isRead === 0 ? '未读' : '已读' }}
            </span>
          </div>

          <h2 class="msg-title">{{ item.title }}</h2>
          <p class="msg-content">{{ item.content }}</p>

          <div class="msg-foot">
            <span class="msg-time">{{ formatDateTime(item.createTime) }}</span>
            <van-button
              v-if="item.isRead === 0"
              type="primary"
              size="small"
              round
              @click="handleReadItem(item)"
            >
              标为已读
            </van-button>
          </div>
        </article>
      </div>
    </van-skeleton>
    </div>
  </van-pull-refresh>
</template>

<style scoped>
.notify-page {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.toolbar-card {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.toolbar-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.35rem 0.5rem;
}

.toolbar-label {
  font-size: var(--elder-scale-body);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.mark-all-btn {
  border: none;
  background: transparent;
  padding: 0 0.35rem;
  color: var(--elder-brand-text);
  font-size: var(--elder-scale-small);
  font-weight: 600;
  cursor: pointer;
}

.mark-all-btn:disabled {
  color: var(--elder-text-muted);
  cursor: not-allowed;
}

.filter-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.65rem;
}

.filter-btn {
  min-height: var(--elder-touch-min);
  padding: 0.45rem 0.35rem;
  border-radius: 12px;
  border: 2px solid #cbd5e1;
  background: #ffffff;
  color: #334155;
  font-size: var(--elder-scale-body);
  font-weight: 700;
  cursor: pointer;
}

.filter-btn.active {
  border-color: var(--elder-brand);
  background-color: var(--elder-brand-soft);
  color: var(--elder-brand-text);
}

.empty-box {
  text-align: center;
  padding: 1.5rem 1rem;
  color: var(--elder-text-muted);
  font-size: var(--elder-scale-body);
}

.msg-list {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.msg-card {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.msg-card.unread {
  border: 2px solid var(--elder-brand);
  background-color: var(--elder-brand-soft);
}

.msg-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.msg-status {
  font-size: var(--elder-scale-small);
  font-weight: 600;
  color: var(--elder-text-muted);
}

.msg-status.status-unread {
  color: var(--elder-urgent-text);
}

.msg-title {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: #0f172a;
}

.msg-content {
  margin: 0;
  font-size: var(--elder-scale-body);
  line-height: 1.6;
  color: #334155;
}

.msg-foot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.45rem 0.75rem;
  margin-top: 0.2rem;
}

.msg-time {
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}
</style>
