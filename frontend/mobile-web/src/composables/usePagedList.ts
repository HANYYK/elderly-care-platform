import { computed, onScopeDispose, ref, shallowRef } from 'vue';
import type { PageResult } from '@shared/index';

export function usePagedList<T extends { id: number }>(
  fetchPage: (pageNum: number, pageSize: number) => Promise<PageResult<T>>,
) {
  const rows = shallowRef<T[]>([]);
  const busy = ref(false);
  const failed = ref(false);
  const more = ref(true);
  const loading = computed(() => busy.value && !rows.value.length);
  let generation = 0;
  let page = 0;

  async function loadMore() {
    if (busy.value || !more.value) return;
    const current = generation;
    busy.value = true;
    failed.value = false;
    try {
      const data = await fetchPage(page + 1, 30);
      if (current !== generation) return;
      const unique = new Map(rows.value.map(row => [row.id, row]));
      for (const row of data.records) unique.set(row.id, row);
      rows.value = Array.from(unique.values());
      page = data.pageNum;
      more.value = data.records.length > 0 && page * data.pageSize < data.total;
    } catch {
      if (current === generation) failed.value = true;
    } finally {
      if (current === generation) busy.value = false;
    }
  }

  function reload() {
    generation++;
    page = 0;
    rows.value = [];
    busy.value = false;
    more.value = true;
    return loadMore();
  }

  onScopeDispose(() => { generation++; });
  return { rows, busy, failed, more, loading, reload, loadMore };
}
