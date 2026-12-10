<script setup lang="ts">
defineProps<{
  title?: string;
  description?: string;
}>();
</script>

<template>
  <div class="page-container">
    <section v-if="title" class="page-header yilin-card">
      <div class="page-header-main">
        <h2 class="page-title">{{ title }}</h2>
        <p v-if="description" class="page-description">{{ description }}</p>
      </div>
      <div v-if="$slots.actions" class="page-header-actions">
        <slot name="actions" />
      </div>
    </section>

    <slot />
  </div>
</template>

<style scoped>
.page-container {
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-4);
  min-width: 0;
}

.page-header {
  padding: var(--yilin-space-4) var(--yilin-space-5);
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--yilin-space-3);
}

.page-header-main {
  min-width: 0;
}

.page-title {
  margin: 0;
  font-size: var(--yilin-font-lg);
  font-weight: 600;
  color: var(--yilin-text-primary);
  line-height: 1.4;
}

.page-description {
  margin: var(--yilin-space-1) 0 0;
  font-size: var(--yilin-font-sm);
  color: var(--yilin-text-secondary);
}

.page-header-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--yilin-space-2);
}
</style>
