<script setup lang="ts">
import { useRouter } from 'vue-router';

const router = useRouter();
</script>

<template>
  <div class="status-page">
    <el-result
      icon="warning"
      title="403 · 暂无访问权限"
      sub-title="当前登录账号缺少访问该页面的权限，请联系系统管理员确认角色配置。"
    >
      <template #extra>
        <el-button type="primary" @click="router.replace('/dashboard')">返回运营概览</el-button>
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
