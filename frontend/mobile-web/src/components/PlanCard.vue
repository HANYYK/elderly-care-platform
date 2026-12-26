<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { showConfirmDialog, showSuccessToast } from 'vant';
import { OrderStatusLabelMap, type OrderVO } from '@shared/index';
import { useMobileAuthStore } from '@/stores/auth';
import { changePlanApi } from '@/api/care';
import { pageOrdersApi } from '@/api/order';

const props = defineProps<{ order: OrderVO }>();
const emit = defineEmits<{ changed: [] }>();
const auth = useMobileAuthStore();
const expanded = ref<string[]>([]);
const rows = ref<OrderVO[]>([]);
const busy = ref(false);
const failed = ref(false);
const pending = (row: OrderVO) => ['PENDING_REVIEW','PENDING_DISPATCH'].includes(row.orderStatus);
const paused = (row: OrderVO) => row.orderStatus === 'PAUSED';
const labels = { pause: '暂停', resume: '恢复', cancel: '取消' };

async function load() {
  if (!props.order.planId) return;
  failed.value = false;
  try {
    const res = await pageOrdersApi({ planId: props.order.planId, pageSize: 24 });
    rows.value = res.data.records.sort((a,b) => a.appointmentDate.localeCompare(b.appointmentDate));
  } catch {
    failed.value = true;
  }
}
async function change(action: keyof typeof labels) {
  if (busy.value) return;
  busy.value = true;
  try {
    await showConfirmDialog({
      title: labels[action] + '周期预约？',
      message: action === 'cancel' ? '本组所有未派单和暂停中的预约都会取消，无法恢复。已派单的服务不受影响。'
        : '仅调整本组尚未结束的未派单时段，已派单的服务不受影响。暂停期间错过的时段不会补约。',
    });
    const res = await changePlanApi(props.order.id, action);
    showSuccessToast('已' + labels[action] + res.data + '次预约');
    emit('changed');
  } catch {
    // 用户取消或请求失败
  } finally {
    busy.value = false;
  }
}
onMounted(load);
</script>

<template>
  <section class="elder-card">
    <h2 class="elder-section-heading">本组周期预约</h2>
    <van-button v-if="failed" block @click="load">重新加载计划</van-button>
    <van-collapse v-else v-model="expanded">
      <van-collapse-item :title="'查看全部 ' + rows.length + ' 次安排'" name="dates">
        <van-cell v-for="row in rows" :key="row.id" :title="row.appointmentDate"
          :value="OrderStatusLabelMap[row.orderStatus]" :is-link="row.id !== order.id"
          :to="row.id === order.id ? undefined : '/orders/' + row.id" />
      </van-collapse-item>
    </van-collapse>
    <div v-if="order.requesterUserId === auth.user?.id" class="actions">
      <van-button v-if="rows.some(pending)" plain round type="primary" :disabled="busy" @click="change('pause')">暂停后续</van-button>
      <van-button v-if="rows.some(paused)" round type="primary" :disabled="busy" @click="change('resume')">恢复预约</van-button>
      <van-button v-if="rows.some(r => pending(r) || paused(r))" plain round type="danger" :disabled="busy" @click="change('cancel')">取消后续</van-button>
    </div>
  </section>
</template>

<style scoped>
.actions { display:flex; gap:10px; flex-wrap:wrap; margin-top:12px; }
</style>
