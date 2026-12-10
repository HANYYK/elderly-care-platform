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
    rowClassName?: string | ((data: { row: any; rowIndex: number }) => string);
    showPagination?: boolean;
  }>(),
  {
    total: 0,
    pageNum: 1,
    pageSize: 10,
    pageSizes: () => [10, 20, 50],
    emptyText: '暂无数据',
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
  emit('update:pageNum', val);
}

function handleSizeChange(val: number) {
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
      :data="props.data"
      :stripe="props.stripe"
      :border="props.border"
      :row-class-name="props.rowClassName"
      :empty-text="props.emptyText"
      style="width: 100%"
    >
      <slot />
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

.pagination-bar {
  margin-top: var(--yilin-space-4);
  display: flex;
  justify-content: flex-end;
}
</style>
