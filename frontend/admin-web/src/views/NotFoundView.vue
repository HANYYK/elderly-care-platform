<script setup lang="ts">
import { useRouter } from 'vue-router';

const router = useRouter();
</script>

<template>
  <div class="status-page">
    <el-result
      icon="info"
      title="404 · 页面不存在"
      sub-title="您访问的页面不存在。"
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
