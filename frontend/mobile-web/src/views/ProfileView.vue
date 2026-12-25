<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { showSuccessToast } from 'vant';
import { RoleLabelMap, formatDateTime, sanitizeTel, type CommunityInfo } from '@shared/index';
import { changePasswordApi, updateProfileApi } from '@/api/auth';
import { getUnreadCountApi } from '@/api/notification';
import { listCommunitiesApi } from '@/api/service';
import { useMobileAuthStore } from '@/stores/auth';
import { useMobileNotificationStore } from '@/stores/notification';
import { openConfirmDialog } from '@/utils/dialog';

const PASSWORD_STRENGTH_RE = /^(?=.*[A-Za-z])(?=.*\d)\S{8,32}$/;
const PHONE_RE = /^1[3-9]\d{9}$/;

const router = useRouter();
const authStore = useMobileAuthStore();
const notificationStore = useMobileNotificationStore();

const community = ref<CommunityInfo | null>(null);
const unreadCount = computed(() => notificationStore.unreadCount);
const profilePopupOpen = ref(false);
const profileSubmitting = ref(false);
const passwordPopupOpen = ref(false);
const passwordSubmitting = ref(false);

const profileForm = reactive({
  realName: '',
  phone: '',
});

const passwordForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
});

const user = computed(() => authStore.user);
const isFamily = computed(() => authStore.isFamilyPort);
const roleLabel = computed(() => {
  const code = user.value?.roles?.[0] ?? user.value?.userType ?? 'ELDER';
  return RoleLabelMap[code] ?? code;
});
const formattedLastLoginTime = computed(() => {
  const raw = user.value?.lastLoginTime;
  return raw ? formatDateTime(raw) : '暂无记录';
});
const communityTelHref = computed(() => {
  const clean = sanitizeTel(community.value?.contactPhone);
  return clean ? `tel:${clean}` : '';
});

function openEditProfile() {
  profileForm.realName = user.value?.realName ?? '';
  profileForm.phone = user.value?.phone ?? '';
  profilePopupOpen.value = true;
}

function openChangePassword() {
  passwordForm.oldPassword = '';
  passwordForm.newPassword = '';
  passwordForm.confirmPassword = '';
  passwordPopupOpen.value = true;
}

function validateRealName(val: string): boolean | string {
  const trimmed = (val ?? '').trim();
  if (!trimmed) return '请输入真实姓名';
  if (trimmed.length > 50) return '真实姓名长度不能超过50个字符';
  return true;
}

function validateNewPassword(val: string): boolean | string {
  if (!PASSWORD_STRENGTH_RE.test(val || '')) {
    return '新密码需为8-32位且同时包含字母和数字';
  }
  if (val === passwordForm.oldPassword) {
    return '新密码不能与原密码相同';
  }
  return true;
}

function validateConfirmPassword(val: string): boolean | string {
  if (val !== passwordForm.newPassword) {
    return '两次输入的新密码不一致';
  }
  return true;
}

async function handleSubmitProfile() {
  profileSubmitting.value = true;
  try {
    await updateProfileApi({
      realName: profileForm.realName.trim(),
      phone: profileForm.phone.trim(),
    });
    await authStore.fetchCurrentUser();
    profilePopupOpen.value = false;
    showSuccessToast('个人资料已更新');
  } catch {
    // 统一由拦截器提示
  } finally {
    profileSubmitting.value = false;
  }
}

async function handleSubmitPassword() {
  passwordSubmitting.value = true;
  try {
    await changePasswordApi({
      oldPassword: passwordForm.oldPassword,
      newPassword: passwordForm.newPassword,
      confirmPassword: passwordForm.confirmPassword,
    });
    passwordPopupOpen.value = false;
    showSuccessToast('密码已修改，请重新登录');
    authStore.clearSession();
    await router.replace('/login');
  } catch {
    // 统一由拦截器提示
  } finally {
    passwordSubmitting.value = false;
  }
}

async function loadCommunityDetail() {
  try {
    const [res, unreadRes] = await Promise.all([
      listCommunitiesApi(),
      getUnreadCountApi().catch(() => ({ data: 0 })),
    ]);
    const commId = user.value?.communityId;
    community.value = res.data.find((c) => c.id === commId) ?? res.data[0] ?? null;
    notificationStore.setUnreadCount(Number(unreadRes.data ?? 0));
  } catch {
    community.value = null;
  }
}

async function handleLogout() {
  try {
    await openConfirmDialog({
      title: '退出登录',
      message: '确定要退出当前账号吗？',
      confirmButtonText: '确定退出',
      cancelButtonText: '取消',
      confirmButtonColor: '#b91c1c',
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
      <h3 class="elder-section-heading block-title">个人与社区联系信息</h3>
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
            {{ community?.contactName || '-' }}
            <a v-if="communityTelHref" :href="communityTelHref" class="profile-tel-link">
              <van-icon name="phone-o" size="16" aria-hidden="true" />
              {{ community?.contactPhone }}
            </a>
          </span>
        </div>
        <div class="kv-item">
          <span class="kv-label">服务驿站</span>
          <span class="kv-value">{{ community?.address || '-' }}</span>
        </div>
        <div class="kv-item">
          <span class="kv-label">最近登录</span>
          <span class="kv-value">{{ formattedLastLoginTime }}</span>
        </div>
      </div>
    </section>

    <section class="elder-card menu-card">
      <van-cell-group :border="false">
        <van-cell
          title="站内消息通知"
          label="订单进度、派单提醒与社区回执"
          icon="bell-o"
          is-link
          clickable
          @click="router.push('/notifications')"
        >
          <template v-if="unreadCount > 0" #value>
            <van-badge :content="unreadCount" max="99" />
          </template>
        </van-cell>

        <van-cell
          v-if="isFamily"
          title="我的绑定"
          label="申请绑定家人并查看审核进度"
          icon="friends-o"
          is-link
          clickable
          @click="router.push('/family')"
        />

        <van-cell
          v-if="isFamily"
          title="紧急情况上报（家人）"
          label="家人跌倒、不适等紧急情况快速通知社区"
          icon="warning-o"
          is-link
          clickable
          @click="router.push('/emergency')"
        />

        <van-cell
          title="修改个人资料"
          icon="edit"
          is-link
          clickable
          @click="openEditProfile"
        />

        <van-cell
          title="修改登录密码"
          icon="lock"
          is-link
          clickable
          @click="openChangePassword"
        />
      </van-cell-group>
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

    <van-popup v-model:show="profilePopupOpen" position="bottom" round closeable teleport="body" close-on-popstate>
      <div class="sheet-wrap">
        <h3 class="sheet-title">修改个人资料</h3>
        <van-form @submit="handleSubmitProfile">
          <van-cell-group inset>
            <van-field
              v-model="profileForm.realName"
              name="realName"
              label="真实姓名"
              label-align="top"
              placeholder="请输入真实姓名"
              maxlength="50"
              :rules="[{ validator: validateRealName }]"
            />
            <van-field
              v-model="profileForm.phone"
              name="phone"
              label="联系电话"
              label-align="top"
              type="tel"
              maxlength="11"
              placeholder="请输入11位手机号"
              :rules="[
                { required: true, message: '请输入联系电话' },
                { pattern: PHONE_RE, message: '请输入正确的11位手机号' },
              ]"
            />
          </van-cell-group>
          <div class="sheet-submit">
            <van-button
              type="primary"
              size="large"
              block
              round
              native-type="submit"
              :loading="profileSubmitting"
              class="touch-target"
            >
              保存资料
            </van-button>
          </div>
        </van-form>
      </div>
    </van-popup>

    <van-popup v-model:show="passwordPopupOpen" position="bottom" round closeable teleport="body" close-on-popstate>
      <div class="sheet-wrap">
        <h3 class="sheet-title">修改登录密码</h3>
        <p class="sheet-tip">新密码需为 8-32 位字母与数字组合，改密成功后需重新登录</p>
        <van-form @submit="handleSubmitPassword">
          <van-cell-group inset>
            <van-field
              v-model="passwordForm.oldPassword"
              name="oldPassword"
              type="password"
              label="原密码"
              label-align="top"
              placeholder="请输入当前登录密码"
              :rules="[{ required: true, message: '请输入原密码' }]"
            />
            <van-field
              v-model="passwordForm.newPassword"
              name="newPassword"
              type="password"
              label="新密码"
              label-align="top"
              placeholder="8-32位字母与数字组合"
              :rules="[
                { required: true, message: '请输入新密码' },
                { validator: validateNewPassword },
              ]"
            />
            <van-field
              v-model="passwordForm.confirmPassword"
              name="confirmPassword"
              type="password"
              label="确认密码"
              label-align="top"
              placeholder="请再次输入新密码"
              :rules="[
                { required: true, message: '请再次输入新密码' },
                { validator: validateConfirmPassword },
              ]"
            />
          </van-cell-group>
          <div class="sheet-submit">
            <van-button
              type="primary"
              size="large"
              block
              round
              native-type="submit"
              :loading="passwordSubmitting"
              class="touch-target"
            >
              确认修改密码
            </van-button>
          </div>
        </van-form>
      </div>
    </van-popup>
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
  background: var(--elder-hero-gradient);
  color: #ffffff;
  font-size: var(--elder-scale-hero);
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
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.block-title {
  margin: 0 0 0.75rem;
}

.kv-list {
  display: flex;
  flex-direction: column;
  gap: 0.7rem;
}

.kv-item {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: flex-start;
  gap: 0.25rem 0.75rem;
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
  min-width: 0;
  color: var(--elder-text-primary);
  font-weight: 400;
  text-align: right;
  word-break: break-word;
}

.menu-card {
  padding: 0.25rem 0.35rem;
}

.menu-card :deep(.van-cell) {
  align-items: center;
  padding-top: 0.85rem;
  padding-bottom: 0.85rem;
  font-size: var(--elder-scale-body);
}

.menu-card :deep(.van-cell__title) {
  font-weight: 600;
  color: var(--elder-text-primary);
}

.menu-card :deep(.van-cell__label) {
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.menu-card :deep(.van-cell__left-icon) {
  font-size: var(--elder-scale-title);
  color: var(--elder-brand-text);
  margin-right: 0.65rem;
}

.logout-btn {
  margin-top: 0.25rem;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.sheet-wrap {
  padding: 1.25rem 1rem 1.5rem;
}

.sheet-title {
  margin: 0 0 0.65rem;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.sheet-tip {
  margin: 0 0 0.75rem;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-muted);
}

.sheet-submit {
  margin-top: 1rem;
}

.profile-tel-link {
  display: inline-flex;
  align-items: center;
  gap: 0.2rem;
  margin-left: 0.35rem;
  padding: 0.1rem 0.5rem;
  border-radius: 999px;
  background: var(--elder-brand-soft);
  color: var(--elder-brand-text);
  font-weight: 600;
  text-decoration: none;
}
</style>
