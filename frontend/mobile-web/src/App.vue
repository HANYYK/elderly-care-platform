<script setup lang="ts">
import { useMobileAuthStore } from '@/stores/auth';

const authStore = useMobileAuthStore();
</script>

<template>
  <div class="mobile-viewport-frame" :class="{ 'is-large-text': authStore.largeText }">
    <router-view />
  </div>
</template>
