<template>
  <section class="filter-card yilin-card">
    <div class="filter-fields">
      <slot />
    </div>
    <div v-if="$slots.actions" class="filter-actions">
      <slot name="actions" />
    </div>
  </section>
</template>

<style scoped>
.filter-card {
  padding: var(--yilin-space-4);
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--yilin-space-3);
}

.filter-fields {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--yilin-space-3);
  flex: 1 1 auto;
  min-width: 0;
}

.filter-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--yilin-space-2);
  margin-inline-start: auto;
}

.filter-fields :deep(.el-input),
.filter-fields :deep(.el-select),
.filter-fields :deep(.el-date-editor) {
  --el-component-size: 32px;
}
</style>
