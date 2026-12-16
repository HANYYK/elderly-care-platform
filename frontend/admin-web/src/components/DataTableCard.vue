<script setup lang="ts">
const props = withDefaults(
  defineProps<{
    data: unknown[];
    loading: boolean;
    total?: number;
    pageNum?: number;
    pageSize?: number;
    pageSizes?: number[];
    emptyText?: string;
    stripe?: boolean;
    border?: boolean;
    rowClassName?: string | ((data: { row: Record<string, unknown>; rowIndex: number }) => string);
    showPagination?: boolean;
  }>(),
  {
    total: 0,
    pageNum: 1,
    pageSize: 10,
    pageSizes: () => [10, 20, 50],
    emptyText: '暂无相关数据',
    stripe: true,
    border: false,
    showPagination: true,
  }
);

const emit = defineEmits<{
  (e: 'update:pageNum', value: number): void;
  (e: 'update:pageSize', value: number): void;
}>();

function handleCurrentChange(val: number) {
  if (val === props.pageNum) return;
  emit('update:pageNum', val);
}

function handleSizeChange(val: number) {
  if (val === props.pageSize) return;
  emit('update:pageSize', val);
}
</script>

<template>
  <section class="data-table-card yilin-card">
    <div v-if="$slots.header" class="table-card-header">
      <slot name="header" />
    </div>

    <el-skeleton v-if="props.loading && props.data.length === 0" :rows="6" animated class="table-skeleton" />

    <el-table
      v-else
      v-loading="props.loading"
      size="default"
      :data="props.data"
      :stripe="props.stripe"
      :border="props.border"
      :row-class-name="props.rowClassName"
      :empty-text="props.emptyText"
      style="width: 100%"
    >
      <slot />
      <template #empty>
        <el-empty :description="props.emptyText" :image-size="96" class="table-empty">
          <template #image>
            <svg viewBox="0 0 120 96" width="120" height="96" fill="none" aria-hidden="true">
              <rect x="16" y="18" width="88" height="62" rx="10" fill="#f8fafc" stroke="#e2e8f0" stroke-width="2" />
              <rect x="28" y="30" width="64" height="10" rx="4" fill="#e7f1f0" />
              <rect x="28" y="47" width="44" height="8" rx="4" fill="#e2e8f0" />
              <rect x="28" y="61" width="54" height="8" rx="4" fill="#e2e8f0" />
              <circle cx="88" cy="64" r="14" fill="#ffffff" stroke="#0f766e" stroke-width="2" />
              <path d="M83 64h10M88 59v10" stroke="#0f766e" stroke-width="2" stroke-linecap="round" />
            </svg>
          </template>
        </el-empty>
      </template>
    </el-table>

    <div v-if="props.showPagination" class="pagination-bar">
      <el-pagination
        :current-page="props.pageNum"
        :page-size="props.pageSize"
        :total="props.total"
        :page-sizes="props.pageSizes"
        layout="total, sizes, prev, pager, next"
        @current-change="handleCurrentChange"
        @size-change="handleSizeChange"
      />
    </div>
  </section>
</template>

<style scoped>
.data-table-card {
  padding: var(--yilin-space-4);
  min-width: 0;
}

.table-card-header {
  margin-bottom: var(--yilin-space-3);
}

.table-skeleton {
  padding: var(--yilin-space-3) 0;
}

.table-empty {
  padding: var(--yilin-space-5) 0;
}

.pagination-bar {
  margin-top: var(--yilin-space-4);
  display: flex;
  justify-content: flex-end;
}
</style>
