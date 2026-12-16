<script setup lang="ts">
import { computed } from 'vue';
import { useRouter } from 'vue-router';
import { resolveDefaultAdminRoute } from '@/router';
import { useAuthStore } from '@/stores/auth';

const router = useRouter();
const authStore = useAuthStore();
const homeRoute = computed(() => resolveDefaultAdminRoute(authStore));
</script>

<template>
  <div class="status-page">
    <el-result
      icon="warning"
      title="403 · 暂无访问权限"
      sub-title="当前登录账号缺少访问该页面的权限，请联系系统管理员确认角色配置。"
    >
      <template #extra>
        <el-button type="primary" @click="router.replace(homeRoute)">返回首页</el-button>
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
