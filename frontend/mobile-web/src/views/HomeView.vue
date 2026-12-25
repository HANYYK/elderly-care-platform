<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import {
  RoleLabelMap,
  ServiceCategoryLabelMap,
  sanitizeTel,
  type CommunityInfo,
  type ServiceItemVO,
} from '@shared/index';
import { dismissKeyboard } from '@/composables/useMobileViewport';
import { getUnreadCountApi } from '@/api/notification';
import { listCommunitiesApi, listServiceItemsApi } from '@/api/service';
import { useMobileAuthStore } from '@/stores/auth';
import { useMobileNotificationStore } from '@/stores/notification';
import FamilyHomeView from '@/views/FamilyHomeView.vue';

import {pageOrdersApi} from '@/api/order';
import {OrderStatusLabelMap, ShiftSlotLabelMap, type OrderVO} from '@shared/index';
const visits = ref<OrderVO[]>([]);
const last = ref<OrderVO>();
async function loadVisits(){
  const date=new Date();
  const today=[date.getFullYear(),String(date.getMonth()+1).padStart(2,'0'),String(date.getDate()).padStart(2,'0')].join('-');
  const [current,done,rated]=await Promise.all([
    pageOrdersApi({pageNum:1,pageSize:50,dateFrom:today,dateTo:today}),
    pageOrdersApi({pageNum:1,pageSize:1,orderStatus:'COMPLETED'}),
    pageOrdersApi({pageNum:1,pageSize:1,orderStatus:'EVALUATED'})]);
  visits.value=current.data.records.filter(o=>!['CANCELLED','REVIEW_REJECTED','COMPLETED','EVALUATED'].includes(o.orderStatus));
  last.value=[...done.data.records,...rated.data.records].sort((a,b)=>b.appointmentDate.localeCompare(a.appointmentDate))[0];
}
const router = useRouter();
const authStore = useMobileAuthStore();
const notificationStore = useMobileNotificationStore();

const loading = ref(false);
const refreshing = ref(false);
const featuredServices = ref<ServiceItemVO[]>([]);
const currentCommunity = ref<CommunityInfo | null>(null);
const selectedService = ref<ServiceItemVO | null>(null);
const detailVisible = ref(false);
const emergencyNoticeOpen = ref(false);

const communityTelHref = computed(() => {
  const clean = sanitizeTel(currentCommunity.value?.contactPhone);
  return clean ? `tel:${clean}` : '';
});

const user = computed(() => authStore.user);
const roleLabel = computed(() => {
  const code = user.value?.roles?.[0] ?? user.value?.userType ?? 'ELDER';
  return RoleLabelMap[code] ?? code;
});

async function loadHomeData(silent = false) {
  if (!silent) {
    loading.value = true;
  }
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

async function handlePullRefresh() {
  try {
    const [, , unreadRes] = await Promise.all([
      loadHomeData(true),
      loadVisits().catch(() => {}),
      getUnreadCountApi().catch(() => null),
    ]);
    if (unreadRes) {
      notificationStore.setUnreadCount(Number(unreadRes.data ?? 0));
    }
  } finally {
    refreshing.value = false;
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

async function handleEmergencyNotice() {
  await dismissKeyboard();
  emergencyNoticeOpen.value = true;
}

onMounted(() => {
  if (!authStore.isFamilyPort) {
    loadHomeData();
    void loadVisits().catch(()=>{});
  }
});
</script>

<template>
  <FamilyHomeView v-if="authStore.isFamilyPort" />

  <template v-else>
    <van-pull-refresh v-model="refreshing" @refresh="handlePullRefresh">
      <div class="home-page">
    <section class="elder-card greeting-card">
      <div class="greeting-top">
        <div class="greeting-user">
          <div class="greeting-avatar" aria-hidden="true">
            {{ (user?.realName || user?.username || '长').slice(0, 1) }}
          </div>
          <div>
            <p class="greeting-hi">您好，{{ user?.realName || user?.username }}</p>
            <p class="greeting-comm">{{ user?.communityName || '社区服务中心' }}</p>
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
        <span>{{ notificationStore.unreadCount }} 条未读消息</span>
      </span>
      <van-icon name="arrow" size="18" aria-hidden="true" />
    </button>

    <section class="emergency-hero-wrap" aria-label="紧急求助">
      <button
        type="button"
        class="emergency-hero-btn touch-target"
        aria-label="紧急求助"
        @click="router.push('/emergency')"
      >
        <div class="emergency-hero-icon" aria-hidden="true">
          <van-icon name="warning-o" size="34" />
        </div>
        <div class="emergency-hero-text">
          <span class="emergency-hero-title">紧急求助</span>
          <span class="emergency-hero-desc">提交后请查看受理状态</span>
        </div>
        <van-icon name="arrow" size="22" aria-hidden="true" />
      </button>
    </section>

    <van-cell v-for="visit in visits" :key="visit.id" is-link :to="'/orders/'+visit.id"
      :title="'今日 · '+visit.serviceItemName" :label="ShiftSlotLabelMap[visit.appointmentSlot]+' · '+OrderStatusLabelMap[visit.orderStatus]" />
    <van-cell v-if="last" is-link :to="{path:'/booking',query:{serviceItemId:last.serviceItemId}}" :title="'再次预约 · '+last.serviceItemName"/>
    <section class="quick-actions" aria-label="常用服务">
      <button v-for="[type,label,icon] in [['CLEANING','上门助洁','brush-o'],['BATH','上门助浴','hot-o'],['ESCORT','陪同就医','guide-o'],['MEAL','助餐服务','shop-o']]"
        :key="type" :aria-label="label" type="button" class="elder-card action-card touch-target" @click="router.push({path:'/services',query:{category:type}})">
        <van-icon :name="icon" size="28"/><span class="action-title">{{label}}</span>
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
        <span class="action-title">查看服务</span>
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
        <span class="action-title">查看社区电话</span>
        <span class="action-desc">社区值班电话与急救指引</span>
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
            <p v-if="item.description" class="item-desc">{{ item.description }}</p>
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
      </div>
    </van-pull-refresh>

    <van-popup v-model:show="detailVisible" position="bottom" round closeable teleport="body" close-on-popstate>
      <div v-if="selectedService" class="detail-popup">
        <h2 class="popup-title">{{ selectedService.itemName }}</h2>
        <div class="popup-meta">
          <span>{{ ServiceCategoryLabelMap[selectedService.category] ?? selectedService.category }}</span>
          <span>·</span>
          <span>参考价 ¥{{ Number(selectedService.price).toFixed(2) }}/次</span>
          <span>·</span>
          <span>{{ selectedService.durationMinutes }} 分钟</span>
        </div>
        <p v-if="selectedService.description" class="popup-desc">{{ selectedService.description }}</p>
        <van-button type="primary" size="large" block round @click="goBookSelectedService">
          立即预约
        </van-button>
        <van-button type="primary" plain size="large" block round @click="goToServices">
          全部服务
        </van-button>
      </div>
    </van-popup>

    <van-dialog
      v-model:show="emergencyNoticeOpen"
      teleport="body"
      close-on-popstate
      title="社区紧急求助指引"
      confirm-button-text="我知道了"
      confirm-button-color="#0f766e"
    >
      <div class="notice-dialog-body">
        <p class="notice-dialog-line">
          所属社区联系人：<strong>{{ currentCommunity?.contactName || '社区值班员' }}</strong>
        </p>
        <a v-if="communityTelHref" :href="communityTelHref" class="notice-dial-btn touch-target">
          <van-icon name="phone-o" size="20" aria-hidden="true" />
          <span>拨打社区电话 {{ currentCommunity?.contactPhone }}</span>
        </a>
        <p v-else class="notice-dialog-muted">暂未登记社区值班电话，请联系社区居委会</p>
        <p class="notice-dialog-warn">
          如遇突发危重疾病或生命危险，请立即拨打国家急救电话 120 或报警电话 110！
        </p>
        <div class="notice-urgent-row">
          <a href="tel:120" class="notice-urgent-pill touch-target">拨打 120</a>
          <a href="tel:110" class="notice-urgent-pill touch-target">拨打 110</a>
        </div>
      </div>
    </van-dialog>
  </template>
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
  color: var(--elder-brand-text);
  font-size: var(--elder-scale-small);
  font-weight: 600;
  padding-top: 0.2rem;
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
  padding: 1.5rem 1.25rem 1.5rem;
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

.notice-dialog-body {
  padding: 0.75rem 1.25rem 1rem;
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  text-align: left;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
}

.notice-dialog-line,
.notice-dialog-muted,
.notice-dialog-warn {
  margin: 0;
  line-height: 1.55;
}

.notice-dialog-muted {
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.notice-dialog-warn {
  font-size: var(--elder-scale-small);
  color: var(--elder-urgent-text);
  font-weight: 600;
}

.notice-dial-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 0.45rem;
  padding: 0.65rem 1rem;
  border-radius: 999px;
  background: var(--elder-brand-soft);
  border: 1.5px solid var(--elder-brand);
  color: var(--elder-brand-text);
  font-size: var(--elder-scale-body);
  font-weight: 700;
  text-decoration: none;
}

.notice-urgent-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.6rem;
}

.notice-urgent-pill {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 999px;
  background: var(--elder-urgent-strong);
  color: #ffffff;
  font-size: var(--elder-scale-body);
  font-weight: 700;
  text-decoration: none;
}
</style>
