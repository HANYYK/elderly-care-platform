<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { showDialog } from 'vant';
import {
  RoleLabelMap,
  ServiceCategoryLabelMap,
  type CommunityInfo,
  type ServiceItemVO,
} from '@shared/index';
import { listCommunitiesApi, listServiceItemsApi } from '@/api/service';
import { useMobileAuthStore } from '@/stores/auth';
import { useMobileNotificationStore } from '@/stores/notification';
import FamilyHomeView from '@/views/FamilyHomeView.vue';

const router = useRouter();
const authStore = useMobileAuthStore();
const notificationStore = useMobileNotificationStore();

const loading = ref(false);
const featuredServices = ref<ServiceItemVO[]>([]);
const currentCommunity = ref<CommunityInfo | null>(null);
const selectedService = ref<ServiceItemVO | null>(null);
const detailVisible = ref(false);

const user = computed(() => authStore.user);
const roleLabel = computed(() => {
  const code = user.value?.roles?.[0] ?? user.value?.userType ?? 'ELDER';
  return RoleLabelMap[code] ?? code;
});

async function loadHomeData() {
  loading.value = true;
  try {
    const [itemsRes, commRes] = await Promise.all([
      listServiceItemsApi(),
      listCommunitiesApi(),
    ]);
    featuredServices.value = itemsRes.data.slice(0, 3);
    const commId = user.value?.communityId;
    currentCommunity.value =
      commRes.data.find((c) => c.id === commId) ?? commRes.data[0] ?? null;
  } catch {
    // 全局拦截器已统一提示
  } finally {
    loading.value = false;
  }
}

function goToServices() {
  detailVisible.value = false;
  router.push('/services');
}

function goBookSelectedService() {
  if (!selectedService.value) return;
  const serviceItemId = String(selectedService.value.id);
  detailVisible.value = false;
  router.push({ path: '/booking', query: { serviceItemId } });
}

function openServiceDetail(item: ServiceItemVO) {
  selectedService.value = item;
  detailVisible.value = true;
}

function handleEmergencyNotice() {
  const phone = currentCommunity.value?.contactPhone || '社区值班电话';
  const contact = currentCommunity.value?.contactName || '社区值班员';
  showDialog({
    title: '社区紧急求助指引',
    message:
      `所属社区联系人：${contact}（${phone}）。\n\n` +
      '如遇突发危重疾病或生命危险，请立即拨打国家急救电话 120 或报警电话 110！',
    confirmButtonText: '我知道了',
    confirmButtonColor: '#0f766e',
  });
}

onMounted(() => {
  if (!authStore.isFamilyPort) {
    loadHomeData();
  }
});
</script>

<template>
  <FamilyHomeView v-if="authStore.isFamilyPort" />

  <div v-else class="home-page">
    <section class="elder-card greeting-card">
      <div class="greeting-top">
        <div class="greeting-user">
          <div class="greeting-avatar" aria-hidden="true">
            {{ (user?.realName || user?.username || '长').slice(0, 1) }}
          </div>
          <div>
            <p class="greeting-hi">您好，{{ user?.realName || user?.username }}</p>
            <p class="greeting-comm">{{ user?.communityName || '颐邻社区服务中心' }}</p>
          </div>
        </div>
        <span class="role-badge">{{ roleLabel }}</span>
      </div>
    </section>

    <button
      v-if="notificationStore.unreadCount > 0"
      type="button"
      class="elder-unread-strip touch-target"
      @click="router.push('/notifications')"
    >
      <span class="unread-strip-left">
        <van-icon name="bell-o" size="22" aria-hidden="true" />
        <span>您有 {{ notificationStore.unreadCount }} 条未读服务通知，点击查看</span>
      </span>
      <van-icon name="arrow" size="18" aria-hidden="true" />
    </button>

    <section class="emergency-hero-wrap" aria-label="一键紧急求助">
      <button
        type="button"
        class="emergency-hero-btn touch-target"
        @click="router.push('/emergency')"
      >
        <div class="emergency-hero-icon" aria-hidden="true">
          <van-icon name="warning-o" size="34" />
        </div>
        <div class="emergency-hero-text">
          <span class="emergency-hero-title">一键紧急求助上报</span>
          <span class="emergency-hero-desc">跌倒、不适或突发状况，立即通知社区值班员</span>
        </div>
        <van-icon name="arrow" size="22" aria-hidden="true" />
      </button>
    </section>

    <section class="quick-actions" aria-label="快捷入口">
      <button
        type="button"
        class="elder-card action-card primary-action touch-target"
        @click="router.push('/services')"
      >
        <span class="elder-icon-circle" aria-hidden="true">
          <van-icon name="apps-o" size="22" />
        </span>
        <span class="action-title">浏览养老服务</span>
        <span class="action-desc">查看助餐、保洁、助浴等项目</span>
      </button>

      <button
        type="button"
        class="elder-card action-card neutral-action touch-target"
        @click="handleEmergencyNotice"
      >
        <span class="elder-icon-circle neutral-icon-circle" aria-hidden="true">
          <van-icon name="phone-o" size="22" />
        </span>
        <span class="action-title">社区值班热线</span>
        <span class="action-desc">查看联系电话与 120 急救指引</span>
      </button>
    </section>

    <section class="section-block">
      <div class="section-head">
        <h2 class="elder-section-heading">本社区热门服务</h2>
        <button type="button" class="more-btn touch-target" @click="router.push('/services')">
          查看全部
        </button>
      </div>

      <van-skeleton title :row="3" :loading="loading">
        <div v-if="featuredServices.length === 0" class="elder-card empty-box">
          暂无已上架服务项目
        </div>
        <div v-else class="service-list">
          <article
            v-for="item in featuredServices"
            :key="item.id"
            class="elder-card service-item-card"
          >
            <div class="item-top">
              <h3 class="item-name">{{ item.itemName }}</h3>
              <span class="item-price">¥{{ Number(item.price).toFixed(0) }}/次</span>
            </div>
            <div class="item-tags">
              <van-tag type="primary" plain size="medium">
                {{ ServiceCategoryLabelMap[item.category] ?? item.category }}
              </van-tag>
              <van-tag v-if="item.subsidyEligible === 1" type="success" plain size="medium">
                支持助老补贴
              </van-tag>
              <span class="item-duration">约 {{ item.durationMinutes }} 分钟</span>
            </div>
            <p class="item-desc">{{ item.description || '社区认证护理员上门服务' }}</p>
            <van-button
              type="primary"
              plain
              block
              round
              class="detail-btn"
              @click="openServiceDetail(item)"
            >
              查看详情
            </van-button>
          </article>
        </div>
      </van-skeleton>
    </section>

    <van-popup v-model:show="detailVisible" position="bottom" round closeable>
      <div v-if="selectedService" class="detail-popup">
        <h2 class="popup-title">{{ selectedService.itemName }}</h2>
        <div class="popup-meta">
          <span>{{ ServiceCategoryLabelMap[selectedService.category] ?? selectedService.category }}</span>
          <span>·</span>
          <span>参考价 ¥{{ Number(selectedService.price).toFixed(2) }}/次</span>
          <span>·</span>
          <span>{{ selectedService.durationMinutes }} 分钟</span>
        </div>
        <p class="popup-desc">{{ selectedService.description || '暂无补充说明' }}</p>
        <van-button type="primary" size="large" block round @click="goBookSelectedService">
          立即预约
        </van-button>
        <van-button type="primary" plain size="large" block round @click="goToServices">
          前往服务分类浏览全部
        </van-button>
      </div>
    </van-popup>
  </div>
</template>

<style scoped>
.home-page {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.greeting-card {
  border-left: 4px solid var(--elder-brand);
  background: linear-gradient(180deg, #ffffff 0%, #f7fcfa 100%);
}

.greeting-top {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: flex-start;
  gap: 0.5rem 0.75rem;
}

.greeting-user {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  min-width: 0;
}

.greeting-avatar {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: var(--elder-brand-soft);
  color: var(--elder-brand-text);
  font-size: var(--elder-scale-title);
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.greeting-hi {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.greeting-comm {
  margin: 0.2rem 0 0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.role-badge {
  padding: 0.25rem 0.75rem;
  border-radius: 999px;
  background: var(--elder-brand-soft);
  color: var(--elder-brand-text);
  font-size: var(--elder-scale-small);
  font-weight: 600;
  flex-shrink: 0;
}

.greeting-tip {
  margin: 0.75rem 0 0;
  padding-top: 0.65rem;
  border-top: 1px solid #e2e8f0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.elder-unread-strip {
  width: 100%;
  padding: 0.8rem 1rem;
  border-radius: 14px;
  border: 1px solid #99f6e4;
  background: #f0fdfa;
  color: #0f5f59;
  font-size: var(--elder-scale-body);
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  text-align: left;
  cursor: pointer;
}

.unread-strip-left {
  display: inline-flex;
  align-items: center;
  gap: 0.5rem;
}

.emergency-hero-wrap {
  width: 100%;
}

.emergency-hero-btn {
  width: 100%;
  min-height: 120px;
  padding: 1.15rem;
  border-radius: 16px;
  border: none;
  background: var(--elder-urgent-gradient);
  color: #ffffff;
  display: flex;
  align-items: center;
  gap: 0.9rem;
  text-align: left;
  cursor: pointer;
  box-shadow: 0 8px 20px rgba(185, 28, 28, 0.24);
}

.emergency-hero-btn:active {
  transform: scale(0.99);
}

.emergency-hero-icon {
  width: 56px;
  height: 56px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.2);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.emergency-hero-text {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 0.3rem;
}

.emergency-hero-title {
  font-size: var(--elder-scale-title);
  font-weight: 800;
  letter-spacing: 0.02em;
}

.emergency-hero-desc {
  font-size: var(--elder-scale-small);
  color: rgba(255, 255, 255, 0.92);
}

.quick-actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.75rem;
}

.action-card {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  text-align: left;
  gap: 0.45rem;
  cursor: pointer;
}

.neutral-icon-circle {
  background-color: #f1f5f9;
  color: var(--elder-text-secondary);
}

.action-title {
  font-size: var(--elder-scale-body);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.action-desc {
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.section-block {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.section-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem 0.75rem;
}

.more-btn {
  padding: 0.25rem 0.5rem;
  border: none;
  background: transparent;
  color: var(--elder-brand-text);
  font-size: var(--elder-scale-body);
  font-weight: 600;
  white-space: nowrap;
  flex-shrink: 0;
  cursor: pointer;
}

.service-list {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.service-item-card {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
}

.item-top {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: flex-start;
  gap: 0.35rem 0.75rem;
}

.item-name {
  margin: 0;
  min-width: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.item-price {
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: #b45309;
  flex-shrink: 0;
}

.item-tags {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.45rem;
}

.item-duration {
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.item-desc {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
}

.detail-btn {
  margin-top: 0.2rem;
  font-size: var(--elder-scale-body);
  font-weight: 600;
}

.empty-box {
  text-align: center;
  color: var(--elder-text-muted);
  font-size: var(--elder-scale-body);
}

.detail-popup {
  padding: 1.5rem 1.25rem calc(1.5rem + env(safe-area-inset-bottom, 0px));
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.popup-title {
  margin: 0;
  font-size: var(--elder-scale-hero);
  font-weight: 700;
  padding-right: 1.8rem;
}

.popup-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 0.45rem;
  font-size: var(--elder-scale-body);
  font-weight: 600;
  color: var(--elder-brand-text);
}

.popup-desc {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
}
</style>
