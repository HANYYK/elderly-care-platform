<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { formatDateTime, OrderStatusLabelMap, ShiftSlotLabelMap, ServiceCategoryLabelMap,
  type OrderVO, type ServiceItemVO } from '@shared/index';
import { latestNeedsApi, timelineApi, type CareEvent } from '@/api/care';
import { listBookableEldersApi, pageOrdersApi } from '@/api/order';
import { listServiceItemsApi } from '@/api/service';

const props = defineProps<{ elderId?: number }>();
const router = useRouter();
const schedule = ref<OrderVO[]>([]);
const events = ref<CareEvent[]>([]);
const matches = ref<ServiceItemVO[]>([]);
const elder = ref(props.elderId);
const more = ref(false);
const retryAppend = ref(false);
const loading = ref(false);
const failed = ref(false);
const advice = ref('正在匹配服务…');
let page = 1;

async function loadCare(append = false) {
  if (loading.value) return;
  retryAppend.value = append;
  loading.value = true;
  failed.value = false;
  try {
    if (props.elderId) {
      const res = await timelineApi(props.elderId, append ? page + 1 : 1);
      page = append ? page + 1 : 1;
      more.value = res.data.length > 10;
      const previous = append ? events.value : [];
      events.value = [...previous, ...res.data.slice(0, 10)].filter((event, i, all) =>
        all.findIndex(e => e.orderId === event.orderId && e.kind === event.kind) === i);
    } else {
      const date = new Date(Date.now() + 28800000).toISOString().slice(0, 10);
      const rows: OrderVO[] = [];
      for (let n = 1; ; n++) {
        const { data } = await pageOrdersApi({ pageNum: n, pageSize: 100, dateFrom: date, dateTo: date,
          statuses: 'PENDING_REVIEW,PENDING_DISPATCH,DISPATCHED,ACCEPTED,IN_SERVICE,PENDING_CONFIRM,COMPLETED,EVALUATED' });
        rows.push(...data.records);
        if (!data.records.length || rows.length >= data.total) break;
      }
      const slot = { MORNING: 1, AFTERNOON: 2, EVENING: 3 };
      schedule.value = rows.sort((a, b) => slot[a.appointmentSlot] - slot[b.appointmentSlot]);
    }
  } catch {
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

async function recommend() {
  try {
    if (!elder.value) elder.value = (await listBookableEldersApi()).data.records[0]?.id;
    if (!elder.value) {
      advice.value = '关联老人档案后可查看评估建议';
      return;
    }
    const needs = (await latestNeedsApi(elder.value)).data;
    if (!needs) {
      advice.value = '暂无需求评估，可联系社区评估或自行选择服务。';
      return;
    }
    const items = (await listServiceItemsApi({ elderId: elder.value })).data;
    const categories = needs.recommendedServiceList;
    matches.value = categories.flatMap(code => items.filter(item => item.category === code).slice(0, 1));
    advice.value = `依据 ${needs.assessedAt.slice(0, 10)} 的社区需求评估，仅供服务选择参考。`;
    if (!matches.value.length) advice.value += ' 当前社区暂无匹配项目。';
  } catch {
    advice.value = '暂时无法获取评估建议，请稍后刷新。';
  }
}

function book(item?: ServiceItemVO) {
  router.push({ path: '/booking', query: { elderId: elder.value, serviceItemId: item?.id } });
}

onMounted(() => { void loadCare(); void recommend(); });
</script>

<template>
  <div class="care-panel">
    <div class="care-head">
      <h2>{{ elderId ? '照护动态' : '今天的服务' }}</h2>
      <button type="button" :disabled="loading" @click="loadCare()">刷新</button>
    </div>
    <van-loading v-if="loading" size="22px">加载中</van-loading>
    <button v-if="failed" type="button" @click="loadCare(retryAppend)">加载失败，点击重试</button>
    <p v-if="!failed && !loading && !(elderId ? events.length : schedule.length)">
      {{ elderId ? '还没有照护动态' : '今天暂无服务安排' }}
    </p>
    <button v-for="row in schedule" :key="row.id" class="care-row" @click="router.push('/orders/' + row.id)">
      <strong>{{ ShiftSlotLabelMap[row.appointmentSlot] }} · {{ row.serviceItemName }}</strong>
      <span>{{ OrderStatusLabelMap[row.orderStatus] }} ›</span>
    </button>
    <button v-for="e in events" :key="e.kind + e.orderId" class="care-row" @click="router.push('/orders/' + e.orderId)">
      <span>{{ formatDateTime(e.occurredAt, false) }} · {{ e.itemName }}</span>
      <strong :class="{ alert: e.kind === '异常待跟进' }">{{ e.kind }} ›</strong>
    </button>
    <button v-if="more && !failed" type="button" :disabled="loading" @click="loadCare(true)">查看更多动态</button>
    <h2>{{ elderId ? '为家人推荐' : '适合您的服务' }}</h2>
    <p>{{ advice }}</p>
    <button v-for="item in matches" :key="item.id" class="care-row" @click="book(item)">
      <span>{{ ServiceCategoryLabelMap[item.category] }} · {{ item.itemName }}</span>
      <strong>¥{{ Number(item.price).toFixed(2) }} 去预约 ›</strong>
    </button>
    <van-button v-if="!matches.length" round block plain type="primary" @click="book()">自主选择服务</van-button>
  </div>
</template>

<style scoped>
.care-panel { font-size: var(--elder-scale-body); line-height: 1.55; }
.care-head,.care-row { display:flex; align-items:center; justify-content:space-between; gap:10px; flex-wrap:wrap; }
h2 { font-size:var(--elder-scale-title); margin:16px 0 6px; }
.care-head h2 { margin:0; }
button { background:none; border:0; color:#08645e; min-height:48px; font:inherit; }
.care-row { text-align:left; padding:12px; background:#eff9f6; width:100%; border-radius:14px; margin:8px 0; }
p { color:#495e62; margin:4px 0 12px; }
.alert { color:#a62f13; }
</style>
