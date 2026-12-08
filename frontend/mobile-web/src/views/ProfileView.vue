<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { showConfirmDialog, showSuccessToast, showToast } from 'vant';
import { RoleCode, RoleLabelMap, type CommunityInfo } from '@shared/index';
import { getUnreadCountApi } from '@/api/notification';
import { listCommunitiesApi } from '@/api/service';
import { useMobileAuthStore } from '@/stores/auth';

const router = useRouter();
const authStore = useMobileAuthStore();

const community = ref<CommunityInfo | null>(null);
const unreadCount = ref(0);
const largeTextSwitch = computed({
  get: () => authStore.largeText,
  set: (val: boolean) => {
    authStore.setLargeText(val);
    showToast(val ? '已开启长辈大字模式' : '已切回标准字体');
  },
});

const user = computed(() => authStore.user);
const isFamily = computed(
  () =>
    Boolean(user.value?.roles?.includes(RoleCode.FAMILY)) ||
    user.value?.userType === RoleCode.FAMILY
);
const roleLabel = computed(() => {
  const code = user.value?.roles?.[0] ?? user.value?.userType ?? 'ELDER';
  return RoleLabelMap[code] ?? code;
});

async function loadCommunityDetail() {
  try {
    const [res, unreadRes] = await Promise.all([
      listCommunitiesApi(),
      getUnreadCountApi().catch(() => ({ data: 0 })),
    ]);
    const commId = user.value?.communityId;
    community.value = res.data.find((c) => c.id === commId) ?? res.data[0] ?? null;
    unreadCount.value = Number(unreadRes.data ?? 0);
  } catch {
    community.value = null;
  }
}

async function handleLogout() {
  try {
    await showConfirmDialog({
      title: '退出登录',
      message: '确定要退出当前账号吗？',
      confirmButtonText: '确定退出',
      cancelButtonText: '取消',
      confirmButtonColor: '#dc2626',
    });
    await authStore.logout();
    showSuccessToast('已安全退出');
    await router.replace('/login');
  } catch {
    // 取消退出
  }
}

onMounted(loadCommunityDetail);
</script>

<template>
  <div class="profile-page">
    <section class="elder-card user-summary">
      <div class="avatar-circle" aria-hidden="true">
        {{ (user?.realName || user?.username || '长').slice(0, 1) }}
      </div>
      <div class="summary-text">
        <h2 class="summary-name">{{ user?.realName || user?.username }}</h2>
        <div class="summary-tags">
          <van-tag type="primary" size="large">{{ roleLabel }}</van-tag>
          <span class="summary-account">账号：{{ user?.username }}</span>
        </div>
      </div>
    </section>

    <section class="elder-card info-block">
      <h3 class="block-title">个人与社区联系信息</h3>
      <div class="kv-list">
        <div class="kv-item">
          <span class="kv-label">联系电话</span>
          <span class="kv-value">{{ user?.phone || '未登记' }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">所属社区</span>
          <span class="kv-value">{{ user?.communityName || '全平台' }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">社区联系人</span>
          <span class="kv-value">
            {{ community?.contactName || '-' }}（{{ community?.contactPhone || '-' }}）
          </span>
        </div>
        <div class="kv-item">
          <span class="kv-label">服务驿站</span>
          <span class="kv-value">{{ community?.address || '-' }}</span>
        </div>
      </div>
    </section>

    <section class="elder-card notify-entry">
      <div class="setting-row">
        <div>
          <div class="setting-title">
            站内消息通知
            <van-tag v-if="unreadCount > 0" type="danger" round size="medium" style="margin-left: 6px">
              {{ unreadCount }} 未读
            </van-tag>
          </div>
          <div class="setting-sub">查看订单进度、派单提醒与社区应急回执消息</div>
        </div>
        <van-button type="primary" plain round @click="router.push('/notifications')">
          查看消息
        </van-button>
      </div>
    </section>

    <section v-if="isFamily" class="elder-card family-entry">
      <div class="setting-row">
        <div>
          <div class="setting-title">我绑定的老人</div>
          <div class="setting-sub">通过档案编号申请绑定老人并查看审核进度</div>
        </div>
        <van-button type="primary" plain round @click="router.push('/family')">
          进入管理
        </van-button>
      </div>
    </section>

    <section class="elder-card setting-block">
      <div class="setting-row">
        <div>
          <div class="setting-title">长辈大字模式</div>
          <div class="setting-sub">放大全站文字与按钮间距，阅读更省力</div>
        </div>
        <van-switch v-model="largeTextSwitch" size="26px" active-color="#0f766e" />
      </div>
    </section>

    <van-button
      type="danger"
      size="large"
      block
      round
      plain
      class="logout-btn"
      @click="handleLogout"
    >
      退出当前账号
    </van-button>
  </div>
</template>

<style scoped>
.profile-page {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.user-summary {
  display: flex;
  align-items: center;
  gap: 0.95rem;
}

.avatar-circle {
  width: 56px;
  height: 56px;
  border-radius: 50%;
  background: linear-gradient(145deg, #0f766e 0%, #14b8a6 100%);
  color: #ffffff;
  font-size: 1.4rem;
  font-weight: 700;
  display: grid;
  place-items: center;
  flex-shrink: 0;
}

.summary-name {
  margin: 0 0 0.35rem;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.summary-tags {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.5rem;
}

.summary-account {
  font-size: var(--elder-scale-body);
  color: var(--elder-text-muted);
}

.block-title {
  margin: 0 0 0.75rem;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.kv-list {
  display: flex;
  flex-direction: column;
  gap: 0.7rem;
}

.kv-item {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 0.75rem;
  font-size: var(--elder-scale-body);
  border-bottom: 1px solid #f1f5f9;
  padding-bottom: 0.55rem;
}

.kv-item:last-child {
  border-bottom: none;
  padding-bottom: 0;
}

.kv-label {
  color: var(--elder-text-muted);
  flex-shrink: 0;
}

.kv-value {
  color: var(--elder-text-primary);
  font-weight: 600;
  text-align: right;
}

.setting-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
}

.setting-title {
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.setting-sub {
  margin-top: 0.2rem;
  font-size: 0.95rem;
  color: var(--elder-text-muted);
}

.logout-btn {
  margin-top: 0.4rem;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}
</style>
