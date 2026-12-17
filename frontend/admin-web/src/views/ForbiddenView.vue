<script setup lang="ts">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { resolveDefaultAdminRoute } from '@/router';
import { useAuthStore } from '@/stores/auth';

const route = useRoute();
const router = useRouter();
const authStore = useAuthStore();
const homeRoute = computed(() => resolveDefaultAdminRoute(authStore));
const backLabel = computed(() => (authStore.isAreaAdmin ? '返回区域概览' : '返回工作台'));

const subTitle = computed(() => {
  const reason = route.query.reason;
  if (reason === 'admin_only') {
    return '该功能仅区域管理员可用，请使用区域管理员账号访问。';
  }
  if (reason === 'other_community') {
    return '该数据属于其他社区，当前账号仅可访问所属社区的数据。';
  }
  return '当前登录账号缺少访问该页面的权限，请联系区域管理员确认角色配置。';
});
</script>

<template>
  <div class="status-page">
    <el-result
      icon="warning"
      title="403 · 暂无访问权限"
      :sub-title="subTitle"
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
