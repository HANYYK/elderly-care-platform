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

const router = useRouter();
const authStore = useMobileAuthStore();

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

onMounted(loadHomeData);
</script>

<template>
  <div class="home-page">
    <section class="greeting-card">
      <div class="greeting-top">
        <div>
          <p class="greeting-hi">您好，{{ user?.realName || user?.username }}</p>
          <p class="greeting-comm">{{ user?.communityName || '颐邻社区服务中心' }}</p>
        </div>
        <span class="role-badge">{{ roleLabel }}</span>
      </div>
      <p class="greeting-tip">
        {{
          user?.userType === 'FAMILY'
            ? '您可随时查看社区养老服务项目并关注老人动态'
            : '今日社区各项居家养老服务正常运行中'
        }}
      </p>
    </section>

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
        class="action-card primary-action touch-target"
        @click="router.push('/services')"
      >
        <van-icon name="apps-o" size="28" aria-hidden="true" />
        <span class="action-title">浏览养老服务</span>
        <span class="action-desc">查看助餐、保洁、助浴等项目</span>
      </button>

      <button
        type="button"
        class="action-card urgent-action touch-target"
        @click="handleEmergencyNotice"
      >
        <van-icon name="phone-circle-o" size="28" aria-hidden="true" />
        <span class="action-title">社区值班热线</span>
        <span class="action-desc">查看联系电话与 120 急救指引</span>
      </button>
    </section>

    <section class="section-block">
      <div class="section-head">
        <h2 class="section-title">本社区热门服务</h2>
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
        <van-button type="primary" size="large" block round @click="goToServices">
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
  padding: 1.25rem;
  border-radius: 16px;
  background: linear-gradient(145deg, #0f766e 0%, #115e59 100%);
  color: #ffffff;
}

.greeting-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 0.75rem;
}

.greeting-hi {
  margin: 0;
  font-size: var(--elder-scale-hero);
  font-weight: 700;
}

.greeting-comm {
  margin: 0.25rem 0 0;
  font-size: var(--elder-scale-body);
  color: rgba(255, 255, 255, 0.9);
}

.role-badge {
  padding: 0.25rem 0.75rem;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.2);
  font-size: 0.92rem;
  font-weight: 600;
  flex-shrink: 0;
}

.greeting-tip {
  margin: 0.85rem 0 0;
  font-size: var(--elder-scale-body);
  color: rgba(255, 255, 255, 0.92);
}

.emergency-hero-wrap {
  width: 100%;
}

.emergency-hero-btn {
  width: 100%;
  min-height: 92px;
  padding: 1rem 1.15rem;
  border-radius: 16px;
  border: 2px solid #b91c1c;
  background: linear-gradient(135deg, #dc2626 0%, #b91c1c 100%);
  color: #ffffff;
  display: flex;
  align-items: center;
  gap: 0.9rem;
  text-align: left;
  cursor: pointer;
  box-shadow: 0 6px 16px rgba(185, 28, 28, 0.24);
}

.emergency-hero-btn:active {
  transform: scale(0.99);
}

.emergency-hero-icon {
  width: 54px;
  height: 54px;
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
  gap: 0.25rem;
}

.emergency-hero-title {
  font-size: 1.32rem;
  font-weight: 800;
  letter-spacing: 0.02em;
}

.emergency-hero-desc {
  font-size: 0.96rem;
  color: rgba(255, 255, 255, 0.92);
}

.quick-actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.75rem;
}

.action-card {
  padding: 1rem 0.85rem;
  border-radius: 14px;
  border: 1.5px solid transparent;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  text-align: left;
  gap: 0.35rem;
  cursor: pointer;
}

.primary-action {
  background-color: var(--elder-brand-soft);
  border-color: #99f6e4;
  color: var(--elder-brand);
}

.urgent-action {
  background-color: var(--elder-urgent-soft);
  border-color: #fecaca;
  color: var(--elder-urgent);
}

.action-title {
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.action-desc {
  font-size: 0.94rem;
  color: var(--elder-text-secondary);
}

.section-block {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.section-title {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
}

.more-btn {
  padding: 0.25rem 0.65rem;
  border: none;
  background: transparent;
  color: var(--elder-brand);
  font-size: var(--elder-scale-body);
  font-weight: 600;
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
  justify-content: space-between;
  align-items: flex-start;
  gap: 0.75rem;
}

.item-name {
  margin: 0;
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
  font-size: 0.95rem;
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
  color: var(--elder-brand);
}

.popup-desc {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
}
</style>
