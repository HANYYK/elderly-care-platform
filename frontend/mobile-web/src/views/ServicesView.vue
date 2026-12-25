<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  ServiceCategoryLabelMap,
  type FamilyRelationVO,
  type ServiceCategorySummary,
  type ServiceItemVO,
} from '@shared/index';
import { listMyFamilyBindingsApi } from '@/api/familyBinding';
import { listBookableEldersApi } from '@/api/order';
import { listServiceCategoriesApi, listServiceItemsApi } from '@/api/service';
import { dismissKeyboard } from '@/composables/useMobileViewport';
import { useMobileAuthStore } from '@/stores/auth';
import { safeGetItem } from '@/utils/storage';

const route = useRoute();
const router = useRouter();
const authStore = useMobileAuthStore();

const CATEGORY_ICON_MAP: Record<string, string> = {
  MEAL: 'shop-o',
  CLEANING: 'brush-o',
  BATH: 'hot-o',
  ESCORT: 'guide-o',
  REHAB: 'medal-o',
  COMPANION: 'friends-o',
};

const loading = ref(false);
const categories = ref<ServiceCategorySummary[]>([]);
const items = ref<ServiceItemVO[]>([]);
const activeCategory = ref<string>(String(route.query.category || ''));
const keyword = ref('');

const detailVisible = ref(false);
const activeItem = ref<ServiceItemVO | null>(null);
const activeElderId = ref<number | undefined>(undefined);

function categoryIcon(category: string): string {
  return CATEGORY_ICON_MAP[category] ?? 'apps-o';
}

async function resolveFamilyActiveElder() {
  if (!authStore.isFamilyPort) return;
  try {
    const [elderRes, bindRes] = await Promise.all([
      listBookableEldersApi(),
      listMyFamilyBindingsApi().catch(() => ({ data: [] as FamilyRelationVO[] })),
    ]);
    const elders = elderRes.data.records;
    if (elders.length === 0) return;
    const queryId = Number(route.query.elderId);
    if (queryId && elders.some((e) => e.id === queryId)) {
      activeElderId.value = queryId;
      return;
    }
    const savedId = Number(safeGetItem(`yilin_family_last_elder_${authStore.user?.id ?? 'anon'}`));
    if (savedId && elders.some((e) => e.id === savedId)) {
      activeElderId.value = savedId;
      return;
    }
    const primary = (bindRes.data ?? []).find((b) => b.bindStatus === 'APPROVED' && b.isPrimary === 1);
    if (primary && elders.some((e) => e.id === primary.elderId)) {
      activeElderId.value = primary.elderId;
      return;
    }
    activeElderId.value = elders[0].id;
  } catch {
    // 统一由拦截器提示
  }
}

async function fetchCategories() {
  try {
    const res = await listServiceCategoriesApi(
      activeElderId.value ? { elderId: activeElderId.value } : undefined,
    );
    categories.value = res.data;
  } catch {
    // 统一由拦截器提示
  }
}

async function fetchItems() {
  loading.value = true;
  try {
    const res = await listServiceItemsApi({
      category: activeCategory.value || undefined,
      keyword: keyword.value.trim() || undefined,
      elderId: activeElderId.value,
    });
    items.value = res.data;
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
  }
}

async function handleSearch() {
  await dismissKeyboard();
  await fetchItems();
}

function selectCategory(cat: string) {
  activeCategory.value = cat;
  fetchItems();
}

function openDetail(item: ServiceItemVO) {
  activeItem.value = item;
  detailVisible.value = true;
}

function handleBookService() {
  const itemId = activeItem.value?.id;
  detailVisible.value = false;
  if (!itemId) {
    router.push(activeElderId.value ? { path: '/booking', query: { elderId: String(activeElderId.value) } } : '/booking');
    return;
  }
  const query: Record<string, string> = { serviceItemId: String(itemId) };
  if (activeElderId.value) {
    query.elderId = String(activeElderId.value);
  }
  router.push({ path: '/booking', query });
}

onMounted(async () => {
  await resolveFamilyActiveElder();
  await Promise.all([fetchCategories(), fetchItems()]);
});
</script>

<template>
  <div class="services-page">
    <section class="elder-card search-panel">
      <form class="search-row" role="search" @submit.prevent="handleSearch">
        <input
          v-model="keyword"
          type="search"
          class="search-input"
          placeholder="搜索服务项目"
          enterkeyhint="search"
          autocorrect="off"
          spellcheck="false"
          aria-label="搜索服务项目"
        />
        <van-button type="primary" native-type="submit" class="search-btn">搜索</van-button>
      </form>

      <div class="category-chips" role="group" aria-label="服务分类筛选">
        <button
          type="button"
          class="chip-btn touch-target"
          :class="{ 'is-active': activeCategory === '' }"
          :aria-pressed="activeCategory === ''"
          @click="selectCategory('')"
        >
          全部服务
        </button>
        <button
          v-for="cat in categories"
          :key="cat.category"
          type="button"
          class="chip-btn touch-target"
          :class="{ 'is-active': activeCategory === cat.category }"
          :aria-pressed="activeCategory === cat.category"
          @click="selectCategory(cat.category)"
        >
          {{ cat.label }}
        </button>
      </div>
    </section>

    <van-skeleton title :row="4" :loading="loading">
      <div v-if="items.length === 0" class="elder-card empty-tip">
        <van-empty description="未找到符合条件的服务项目">
          <template #image>
            <svg viewBox="0 0 120 100" width="96" height="80" fill="none" aria-hidden="true">
              <circle cx="60" cy="50" r="38" fill="#e7f1f0" />
              <circle cx="55" cy="46" r="16" stroke="#0f766e" stroke-width="3" fill="#ffffff" />
              <path d="M67 58L79 70" stroke="#0f766e" stroke-width="4" stroke-linecap="round" />
            </svg>
          </template>
        </van-empty>
      </div>

      <div v-else class="service-cards">
        <button
          v-for="item in items"
          :key="item.id"
          type="button"
          class="elder-card service-card"
          @click="openDetail(item)"
        >
          <span class="elder-icon-circle card-icon" aria-hidden="true">
            <van-icon :name="categoryIcon(item.category)" size="22" />
          </span>

          <div class="card-main">
            <div class="card-top">
              <h2 class="card-title">{{ item.itemName }}</h2>
              <span class="card-price">¥{{ Number(item.price).toFixed(0) }}/次</span>
            </div>

            <div class="card-tags">
              <van-tag type="primary" plain size="medium">
                {{ ServiceCategoryLabelMap[item.category] ?? item.category }}
              </van-tag>
              <van-tag v-if="item.subsidyEligible === 1" type="success" plain size="medium">
                助老补贴适用
              </van-tag>
              <span class="card-duration">约 {{ item.durationMinutes }} 分钟</span>
            </div>

            <p v-if="item.description" class="card-desc">{{ item.description }}</p>
          </div>

          <van-icon name="arrow" size="20" class="card-arrow" aria-hidden="true" />
        </button>
      </div>
    </van-skeleton>

    <van-popup v-model:show="detailVisible" position="bottom" round closeable teleport="body" close-on-popstate>
      <div v-if="activeItem" class="detail-sheet">
        <h2 class="sheet-title">{{ activeItem.itemName }}</h2>
        <div class="sheet-info">
          <div class="info-row">
            <span class="info-key">服务分类</span>
            <span class="info-val">
              {{ ServiceCategoryLabelMap[activeItem.category] ?? activeItem.category }}
            </span>
          </div>
          <div class="info-row">
            <span class="info-key">参考收费</span>
            <span class="info-val highlight">¥{{ Number(activeItem.price).toFixed(2) }} / 次</span>
          </div>
          <div class="info-row">
            <span class="info-key">标准时长</span>
            <span class="info-val">{{ activeItem.durationMinutes }} 分钟</span>
          </div>
          <div class="info-row">
            <span class="info-key">社区补贴</span>
            <span class="info-val">
              {{ activeItem.subsidyEligible === 1 ? '支持社区助老补贴' : '暂不参与补贴' }}
            </span>
          </div>
        </div>
        <p v-if="activeItem.description" class="sheet-desc">{{ activeItem.description }}</p>
        <van-button type="primary" size="large" block round @click="handleBookService">
          {{ authStore.isFamilyPort ? '为家人预约' : '立即预约' }}
        </van-button>
      </div>
    </van-popup>
  </div>
</template>

<style scoped>
.services-page {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.search-panel {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.search-row {
  display: flex;
  gap: 0.5rem;
}

.search-input {
  flex: 1;
  min-inline-size: 0;
  min-block-size: var(--elder-touch-min);
  padding: 0.55rem 0.85rem;
  border: 1.5px solid #cbd5e1;
  border-radius: 10px;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-primary);
  background-color: #ffffff;
}

.search-btn {
  min-inline-size: 76px;
  min-block-size: var(--elder-touch-min);
  font-size: var(--elder-scale-body);
  font-weight: 600;
  border-radius: 10px;
  flex-shrink: 0;
  white-space: nowrap;
}

.category-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
}

.chip-btn {
  padding: 0.45rem 0.85rem;
  border: 1.5px solid var(--elder-border);
  border-radius: 999px;
  background-color: #f8fafc;
  color: var(--elder-text-secondary);
  font-size: var(--elder-scale-small);
  font-weight: 600;
  cursor: pointer;
}

.chip-btn.is-active {
  background-color: var(--elder-brand);
  border-color: var(--elder-brand);
  color: #ffffff;
}

.service-cards {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.service-card {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 0.75rem;
  text-align: left;
  cursor: pointer;
}

.service-card:active {
  transform: scale(0.995);
}

.card-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.card-top {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: flex-start;
  gap: 0.35rem 0.5rem;
}

.card-title {
  margin: 0;
  min-width: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.card-price {
  font-size: var(--elder-scale-body);
  font-weight: 700;
  color: #b45309;
  flex-shrink: 0;
}

.card-tags {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.45rem;
}

.card-duration {
  font-size: var(--elder-scale-small);
  color: var(--elder-text-muted);
}

.card-desc {
  margin: 0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.card-arrow {
  color: var(--elder-text-muted);
  flex-shrink: 0;
}

.empty-tip {
  text-align: center;
  padding: 1.5rem 1rem;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-muted);
}

.detail-sheet {
  padding: 1.5rem 1.25rem 1.5rem;
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.sheet-title {
  margin: 0;
  font-size: var(--elder-scale-hero);
  font-weight: 700;
  padding-right: 1.8rem;
}

.sheet-info {
  border: 1px solid var(--elder-border);
  border-radius: 12px;
  padding: 0.75rem 1rem;
  background-color: #f8fafc;
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.info-row {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 0.25rem 0.75rem;
  font-size: var(--elder-scale-body);
}

.info-key {
  color: var(--elder-text-muted);
}

.info-val {
  font-weight: 600;
  color: var(--elder-text-primary);
}

.info-val.highlight {
  color: #b45309;
}

.sheet-desc {
  margin: 0;
  font-size: var(--elder-scale-body);
  color: var(--elder-text-secondary);
}
</style>
