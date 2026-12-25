<script setup lang="ts">
import { onBeforeUnmount, onMounted } from 'vue';
import { setupMobileViewport } from '@/composables/useMobileViewport';

let teardownViewport: (() => void) | null = null;

onMounted(() => {
  teardownViewport = setupMobileViewport();
});

onBeforeUnmount(() => {
  teardownViewport?.();
  teardownViewport = null;
});
</script>

<template>
  <div class="mobile-viewport-frame">
    <router-view />
  </div>
</template>
