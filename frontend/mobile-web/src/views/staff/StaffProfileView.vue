<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { showSuccessToast } from 'vant';
import {
  OrderStatus,
  RoleLabelMap,
  StaffServiceStatusLabelMap,
  type StaffVO,
} from '@shared/index';
import { changePasswordApi, updateProfileApi } from '@/api/auth';
import { getUnreadCountApi } from '@/api/notification';
import { pageOrdersApi } from '@/api/order';
import { pageStaffApi } from '@/api/staff';
import { useMobileAuthStore } from '@/stores/auth';
import { useMobileNotificationStore } from '@/stores/notification';
import { openConfirmDialog } from '@/utils/dialog';

const PASSWORD_STRENGTH_RE = /^(?=.*[A-Za-z])(?=.*\d)\S{8,32}$/;
const PHONE_RE = /^1[3-9]\d{9}$/;

const router = useRouter();
const authStore = useMobileAuthStore();
const notificationStore = useMobileNotificationStore();

const loading = ref(false);
const staffProfile = ref<StaffVO | null>(null);
const monthCompletedCount = ref(0);
const unreadCount = ref(0);

const profilePopupOpen = ref(false);
const profileSubmitting = ref(false);
const profileForm = reactive({
  realName: '',
  phone: '',
});

const passwordPopupOpen = ref(false);
const passwordSubmitting = ref(false);
const passwordForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
});

const user = computed(() => authStore.user);
const displayName = computed(
  () => staffProfile.value?.staffName || user.value?.realName || user.value?.username || '上门服务人员',
);
const ratingText = computed(() => {
  if (staffProfile.value?.avgRating !== null && staffProfile.value?.avgRating !== undefined) {
    return `${Number(staffProfile.value.avgRating).toFixed(2)} 分`;
  }
  return '暂无评分';
});

function getCurrentMonthBounds(): { dateFrom: string; dateTo: string } {
  const now = new Date();
  const year = now.getFullYear();
  const month = now.getMonth() + 1;
  const lastDay = new Date(year, month, 0).getDate();
  const mm = String(month).padStart(2, '0');
  return {
    dateFrom: `${year}-${mm}-01`,
    dateTo: `${year}-${mm}-${String(lastDay).padStart(2, '0')}`,
  };
}

async function loadProfile() {
  loading.value = true;
  try {
    const { dateFrom, dateTo } = getCurrentMonthBounds();
    const [staffRes, completedRes, evaluatedRes, unreadRes] = await Promise.all([
      pageStaffApi({ pageNum: 1, pageSize: 100 }),
      pageOrdersApi({
        pageNum: 1,
        pageSize: 1,
        orderStatus: OrderStatus.COMPLETED,
        assignedToMe: true,
        dateFrom,
        dateTo,
      }),
      pageOrdersApi({
        pageNum: 1,
        pageSize: 1,
        orderStatus: OrderStatus.EVALUATED,
        assignedToMe: true,
        dateFrom,
        dateTo,
      }),
      getUnreadCountApi().catch(() => ({ data: 0 })),
    ]);

    const currentUserId = authStore.user?.id;
    staffProfile.value =
      staffRes.data.records.find((s) => s.userId === currentUserId) ?? null;

    monthCompletedCount.value =
      Number(completedRes.data.total ?? 0) + Number(evaluatedRes.data.total ?? 0);
    unreadCount.value = Number(unreadRes.data ?? 0);
    notificationStore.setUnreadCount(unreadCount.value);
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
  }
}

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
    await loadProfile();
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

async function handleLogout() {
  try {
    await openConfirmDialog({
      title: '退出登录',
      message: '确定要退出当前服务人员账号吗？',
      confirmButtonText: '确认退出',
      cancelButtonText: '取消',
      confirmButtonColor: '#b91c1c',
    });
  } catch {
    return;
  }
  await authStore.logout();
  showSuccessToast('已退出登录');
  await router.replace('/login');
}

onMounted(loadProfile);
</script>

<template>
  <div class="staff-profile-page">
    <van-skeleton title :row="5" :loading="loading">
      <section class="hero-card">
        <div class="hero-top">
          <div>
            <h2 class="staff-name">{{ displayName }}</h2>
            <p class="staff-community">{{ user?.communityName || staffProfile?.communityName || '社区服务驿站' }}</p>
          </div>
          <van-tag type="success" size="medium">
            {{
              staffProfile
                ? StaffServiceStatusLabelMap[staffProfile.serviceStatus] ?? staffProfile.serviceStatus
                : RoleLabelMap.WORKER
            }}
          </van-tag>
        </div>

        <div class="kpi-strip">
          <div class="kpi-cell">
            <span class="kpi-value">{{ ratingText }}</span>
            <span class="kpi-label">服务评分</span>
          </div>
          <div class="kpi-divider" />
          <div class="kpi-cell">
            <span class="kpi-value">{{ monthCompletedCount }} 单</span>
            <span class="kpi-label">本月完成单量</span>
          </div>
        </div>
      </section>

      <section class="elder-card info-card">
        <h3 class="elder-section-heading card-heading">工作档案信息</h3>
        <div v-if="!staffProfile" class="unbind-notice">
          暂时无法接单，请联系社区调度员关联服务人员档案
        </div>
        <div class="kv-row">
          <span class="kv-key">姓名</span>
          <span class="kv-val strong">{{ displayName }}</span>
        </div>
        <div class="kv-row">
          <span class="kv-key">工号</span>
          <span class="kv-val">{{ staffProfile?.staffCode || '未绑定护理工号' }}</span>
        </div>
        <div class="kv-row">
          <span class="kv-key">岗位</span>
          <span class="kv-val">{{ staffProfile?.jobTitle || '上门服务人员' }}</span>
        </div>
        <div class="kv-row">
          <span class="kv-key">联系电话</span>
          <span class="kv-val">{{ staffProfile?.phone || user?.phone || '-' }}</span>
        </div>
        <div class="kv-row">
          <span class="kv-key">登录账号</span>
          <span class="kv-val">{{ user?.username || '-' }}</span>
        </div>
        <div v-if="staffProfile?.skills?.length" class="skills-block">
          <span class="kv-key">持有技能</span>
          <div class="skill-tags">
            <van-tag
              v-for="skill in staffProfile.skills"
              :key="skill.skillId"
              type="primary"
              plain
              size="medium"
            >
              {{ skill.skillName }}
            </van-tag>
          </div>
        </div>
      </section>

      <section class="elder-card menu-card">
        <van-cell-group :border="false">
          <van-cell
            title="站内消息通知"
            icon="bell-o"
            is-link
            clickable
            @click="router.push('/staff/messages')"
          >
            <template v-if="unreadCount > 0" #value>
              <van-badge :content="unreadCount" max="99" />
            </template>
          </van-cell>
          <van-cell
            title="服务须知"
            icon="description-o"
            is-link
            clickable
            @click="router.push('/staff/notice')"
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

      <van-button type="danger" plain size="large" block round @click="handleLogout">
        退出登录
      </van-button>
    </van-skeleton>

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
            <van-button type="primary" size="large" block round native-type="submit" :loading="profileSubmitting">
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
              placeholder="请输入8-32位字母+数字组合"
              :rules="[{ validator: validateNewPassword }]"
            />
            <van-field
              v-model="passwordForm.confirmPassword"
              name="confirmPassword"
              type="password"
              label="确认密码"
              label-align="top"
              placeholder="请再次输入新密码"
              :rules="[{ validator: validateConfirmPassword }]"
            />
          </van-cell-group>
          <div class="sheet-submit">
            <van-button type="primary" size="large" block round native-type="submit" :loading="passwordSubmitting">
              确认修改
            </van-button>
          </div>
        </van-form>
      </div>
    </van-popup>
  </div>
</template>

<style scoped>
.staff-profile-page {
  display: flex;
  flex-direction: column;
  gap: 0.95rem;
}

.hero-card {
  padding: 1.25rem;
  border-radius: 16px;
  background: var(--elder-hero-gradient);
  color: #ffffff;
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.hero-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.75rem;
}

.staff-name {
  margin: 0;
  font-size: var(--elder-scale-hero);
  font-weight: 700;
}

.staff-community {
  margin: 0.25rem 0 0;
  font-size: var(--elder-scale-body);
  color: rgba(255, 255, 255, 0.9);
}

.kpi-strip {
  display: flex;
  align-items: center;
  justify-content: space-around;
  padding-top: 0.85rem;
  border-top: 1px solid rgba(255, 255, 255, 0.2);
}

.kpi-cell {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.2rem;
}

.kpi-value {
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.kpi-label {
  font-size: var(--elder-scale-small);
  color: rgba(255, 255, 255, 0.86);
}

.kpi-divider {
  width: 1px;
  height: 28px;
  background: rgba(255, 255, 255, 0.25);
}

.info-card {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
}

.card-heading {
  margin: 0 0 0.2rem;
}

.kv-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.25rem 0.75rem;
  font-size: var(--elder-scale-body);
}

.kv-key {
  color: var(--elder-text-secondary);
  flex-shrink: 0;
}

.kv-val {
  min-width: 0;
  color: var(--elder-text-primary);
  text-align: right;
  word-break: break-word;
}

.kv-val.strong {
  font-weight: 700;
}

.skills-block {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  padding-top: 0.35rem;
  border-top: 1px dashed var(--elder-border);
}

.skill-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem;
}

.menu-card {
  padding: 0.2rem 0.25rem;
}

.unbind-notice {
  margin-bottom: 0.75rem;
  padding: 0.7rem 0.85rem;
  border-radius: 10px;
  background: #fffbeb;
  border: 1px solid #fde68a;
  color: #92400e;
  font-size: var(--elder-scale-small);
  line-height: 1.55;
}

.sheet-wrap {
  padding: 1.2rem 1rem 1.4rem;
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.sheet-title {
  margin: 0;
  text-align: center;
  font-size: var(--elder-scale-title);
}

.sheet-tip {
  margin: -0.25rem 0 0;
  text-align: center;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.sheet-submit {
  margin-top: 0.9rem;
}
</style>
