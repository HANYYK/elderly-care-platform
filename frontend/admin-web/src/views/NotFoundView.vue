<script setup lang="ts">
import { computed } from 'vue';
import { useRouter } from 'vue-router';
import { resolveDefaultAdminRoute } from '@/router';
import { useAuthStore } from '@/stores/auth';

const router = useRouter();
const authStore = useAuthStore();
const homeRoute = computed(() => resolveDefaultAdminRoute(authStore));
const backLabel = computed(() => (authStore.isAreaAdmin ? '返回区域概览' : '返回工作台'));
</script>

<template>
  <div class="status-page">
    <el-result
      icon="info"
      title="404 · 页面不存在"
      sub-title="您访问的页面不存在。"
    >
      <template #extra>
        <el-button type="primary" @click="router.replace(homeRoute)">{{ backLabel }}</el-button>
      </template>
    </el-result>
  </div>
</template>

<style scoped>
.status-page {
  min-height: 75vh;
  padding: var(--yilin-space-5);
  display: grid;
  place-items: center;
}
</style>
