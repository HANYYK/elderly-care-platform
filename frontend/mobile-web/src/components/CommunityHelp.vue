<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { sanitizeTel, type CommunityInfo } from '@shared/index';
import { listCommunitiesApi } from '@/api/service';

const props = defineProps<{ communityId: number; worker?: boolean }>();
const communities = ref<CommunityInfo[]>([]);
const phone = computed(() => sanitizeTel(communities.value.find(c => c.id === props.communityId)?.contactPhone));
const loading = ref(false);
const failed = ref(false);

async function load() {
  loading.value = true;
  failed.value = false;
  try {
    communities.value = (await listCommunitiesApi()).data;
  } catch {
    failed.value = true;
  } finally {
    loading.value = false;
  }
}
onMounted(load);
</script>

<template>
  <section class="elder-card community-help">
    <h2 class="elder-section-heading">{{ worker ? '现场遇到困难？' : '需要改期或取消？' }}</h2>
    <p>{{ worker ? '无人应答、地址有误或无法服务时，请联系社区调度员，说明订单号和现场情况。' : '请联系社区并告知订单号。社区确认变更前，原预约仍然有效。' }}</p>
    <van-button v-if="phone" block round plain type="primary" :url="'tel:' + phone">拨打社区电话 {{ phone }}</van-button>
    <van-button v-else-if="failed" block round @click="load">电话加载失败，点击重试</van-button>
    <p v-else-if="!loading">暂未查到本社区电话，请直接联系社区服务站。</p>
  </section>
</template>

<style scoped>
.community-help { padding: 1rem; line-height: 1.6; }
</style>
