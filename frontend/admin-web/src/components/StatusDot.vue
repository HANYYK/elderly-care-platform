<script setup lang="ts">
import type { ToneType } from '@shared/index';

withDefaults(
  defineProps<{
    label: string;
    tone?: ToneType;
  }>(),
  {
    tone: 'info',
  },
);
</script>

<template>
  <span class="status-dot" :class="`is-${tone}`">{{ label }}</span>
</template>

<style scoped>
.status-dot {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: var(--yilin-font-sm);
  line-height: 1.4;
  white-space: nowrap;
  color: var(--yilin-text-secondary);
}

.status-dot::before {
  content: '';
  width: 6px;
  height: 6px;
  border-radius: 50%;
  flex-shrink: 0;
  background-color: var(--el-color-info);
}

.status-dot.is-primary {
  color: var(--el-color-primary);
}
.status-dot.is-primary::before {
  background-color: var(--el-color-primary);
}

.status-dot.is-success {
  color: var(--el-color-success);
}
.status-dot.is-success::before {
  background-color: var(--el-color-success);
}

.status-dot.is-warning {
  color: var(--el-color-warning);
}
.status-dot.is-warning::before {
  background-color: var(--el-color-warning);
}

.status-dot.is-danger {
  color: var(--el-color-danger);
}
.status-dot.is-danger::before {
  background-color: var(--el-color-danger);
}

.status-dot.is-info {
  color: var(--yilin-text-secondary);
}
.status-dot.is-info::before {
  background-color: #94a3b8;
}
</style>
