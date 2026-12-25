<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { ShiftSlotLabelMap, type StaffScheduleVO } from '@shared/index';
import { pageMySchedulesApi } from '@/api/staff';

type ScheduleRangeMode = 'today' | 'week';

interface ScheduleDayGroup {
  workDate: string;
  weekdayLabel: string;
  isToday: boolean;
  items: StaffScheduleVO[];
}

const WEEKDAY_NAMES = ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六'];

const SHIFT_META_MAP: Record<string, { name: string; timeRange: string; order: number }> = {
  MORNING: { name: '上午班', timeRange: '08:00 - 12:00', order: 1 },
  AFTERNOON: { name: '下午班', timeRange: '13:30 - 17:30', order: 2 },
  EVENING: { name: '晚间班', timeRange: '18:00 - 21:00', order: 3 },
};

const rangeMode = ref<ScheduleRangeMode>('week');
const loading = ref(false);
const scheduleList = ref<StaffScheduleVO[]>([]);

/** 使用本地日期构造 YYYY-MM-DD，避免东八区凌晨 UTC 偏移导致差一天 */
function formatLocalDate(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

function getWeekdayLabel(dateStr: string): string {
  const parts = dateStr.split('-').map(Number);
  if (parts.length !== 3 || parts.some(Number.isNaN)) return '';
  const dt = new Date(parts[0], parts[1] - 1, parts[2]);
  return WEEKDAY_NAMES[dt.getDay()] ?? '';
}

function getDateBounds(mode: ScheduleRangeMode): { workDateFrom: string; workDateTo: string } {
  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  if (mode === 'today') {
    const todayStr = formatLocalDate(today);
    return { workDateFrom: todayStr, workDateTo: todayStr };
  }
  // 自然周：本周一至本周日
  const day = today.getDay();
  const diffToMonday = day === 0 ? -6 : 1 - day;
  const monday = new Date(today);
  monday.setDate(today.getDate() + diffToMonday);
  const sunday = new Date(monday);
  sunday.setDate(monday.getDate() + 6);
  return {
    workDateFrom: formatLocalDate(monday),
    workDateTo: formatLocalDate(sunday),
  };
}

const todayStr = computed(() => formatLocalDate(new Date()));

const groupedSchedules = computed<ScheduleDayGroup[]>(() => {
  const map = new Map<string, StaffScheduleVO[]>();
  for (const item of scheduleList.value) {
    const list = map.get(item.workDate) ?? [];
    list.push(item);
    map.set(item.workDate, list);
  }

  return Array.from(map.entries())
    .sort(([dateA], [dateB]) => dateB.localeCompare(dateA))
    .map(([workDate, items]) => ({
      workDate,
      weekdayLabel: getWeekdayLabel(workDate),
      isToday: workDate === todayStr.value,
      items: [...items].sort((a, b) => {
        const orderA = SHIFT_META_MAP[a.shiftSlot]?.order ?? 99;
        const orderB = SHIFT_META_MAP[b.shiftSlot]?.order ?? 99;
        return orderA !== orderB ? orderA - orderB : a.id - b.id;
      }),
    }));
});

function getShiftDisplay(slot: string): { name: string; timeRange: string } {
  const mapped = SHIFT_META_MAP[slot];
  if (mapped) return mapped;
  return { name: ShiftSlotLabelMap[slot] ?? slot, timeRange: '' };
}

function getStatusLabel(status: string): string {
  if (status === 'AVAILABLE') return '可接单';
  if (status === 'FULL') return '已满';
  if (status === 'OFF') return '停班';
  return status;
}

function getStatusTagType(status: string): 'success' | 'warning' | 'default' {
  if (status === 'AVAILABLE') return 'success';
  if (status === 'FULL') return 'warning';
  return 'default';
}

function hasQuota(item: StaffScheduleVO): boolean {
  return (
    item.bookedOrders !== null &&
    item.bookedOrders !== undefined &&
    item.maxOrders !== null &&
    item.maxOrders !== undefined
  );
}

async function fetchSchedules() {
  loading.value = true;
  try {
    const { workDateFrom, workDateTo } = getDateBounds(rangeMode.value);
    const res = await pageMySchedulesApi({
      pageNum: 1,
      pageSize: 100,
      workDateFrom,
      workDateTo,
    });
    scheduleList.value = res.data.records;
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
  }
}

function switchRange(mode: ScheduleRangeMode) {
  if (rangeMode.value === mode) return;
  rangeMode.value = mode;
  fetchSchedules();
}

onMounted(fetchSchedules);
</script>

<template>
  <div class="staff-schedule-page">
    <section class="elder-card range-card">
      <div class="range-head">
        <h2 class="range-title">我的排班</h2>
        <van-button plain size="small" round :loading="loading" @click="fetchSchedules">
          刷新
        </van-button>
      </div>

      <div class="segment-row" role="tablist" aria-label="排班时间范围">
        <button
          type="button"
          role="tab"
          :aria-selected="rangeMode === 'today'"
          class="segment-btn touch-target"
          :class="{ active: rangeMode === 'today' }"
          @click="switchRange('today')"
        >
          今天
        </button>
        <button
          type="button"
          role="tab"
          :aria-selected="rangeMode === 'week'"
          class="segment-btn touch-target"
          :class="{ active: rangeMode === 'week' }"
          @click="switchRange('week')"
        >
          本周
        </button>
      </div>
    </section>

    <van-skeleton title :row="5" :loading="loading">
      <div v-if="groupedSchedules.length === 0" class="elder-card empty-card">
        <van-empty description="暂无排班安排">
          <template #image>
            <svg viewBox="0 0 120 100" width="96" height="80" fill="none" aria-hidden="true">
              <circle cx="60" cy="50" r="38" fill="#e7f1f0" />
              <rect x="34" y="30" width="52" height="44" rx="8" fill="#ffffff" stroke="#0f766e" stroke-width="2.5" />
              <path d="M34 43H86" stroke="#0f766e" stroke-width="2.5" />
              <path d="M47 24V34M73 24V34" stroke="#0f766e" stroke-width="2.5" stroke-linecap="round" />
            </svg>
          </template>
        </van-empty>
        <van-button plain type="primary" round @click="fetchSchedules">
          刷新排班
        </van-button>
      </div>

      <div v-else class="group-list">
        <section
          v-for="group in groupedSchedules"
          :key="group.workDate"
          class="elder-card day-card"
        >
          <div class="day-head">
            <div class="day-date-wrap">
              <span class="day-date">{{ group.workDate }}</span>
              <span v-if="group.weekdayLabel" class="day-weekday">{{ group.weekdayLabel }}</span>
            </div>
            <van-tag v-if="group.isToday" type="primary" size="medium">今天</van-tag>
          </div>

          <div class="shift-list">
            <article v-for="item in group.items" :key="item.id" class="shift-item">
              <div class="shift-top">
                <div class="shift-main">
                  <span class="shift-name">{{ getShiftDisplay(item.shiftSlot).name }}</span>
                  <span v-if="getShiftDisplay(item.shiftSlot).timeRange" class="shift-time">
                    {{ getShiftDisplay(item.shiftSlot).timeRange }}
                  </span>
                </div>
                <van-tag :type="getStatusTagType(item.scheduleStatus)" size="medium">
                  {{ getStatusLabel(item.scheduleStatus) }}
                </van-tag>
              </div>

              <div class="shift-bottom">
                <span v-if="hasQuota(item)" class="shift-quota">
                  已约 {{ item.bookedOrders }} / 最多 {{ item.maxOrders }}
                </span>
                <span v-if="item.communityName" class="shift-community">
                  {{ item.communityName }}
                </span>
              </div>
            </article>
          </div>
        </section>
      </div>
    </van-skeleton>
  </div>
</template>

<style scoped>
.staff-schedule-page {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.range-card {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
}

.range-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.65rem;
}

.range-title {
  margin: 0;
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.range-sub {
  margin: 0.2rem 0 0;
  font-size: var(--elder-scale-small);
  color: var(--elder-text-secondary);
}

.segment-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.65rem;
}

.segment-btn {
  min-height: var(--elder-touch-min);
  padding: 0.45rem 0.5rem;
  border-radius: 12px;
  border: 2px solid #cbd5e1;
  background: #ffffff;
  color: var(--elder-text-secondary);
  font-size: var(--elder-scale-body);
  font-weight: 700;
  cursor: pointer;
}

.segment-btn.active {
  border-color: #0f766e;
  background-color: #f0fdfa;
  color: var(--elder-brand-text);
}

.empty-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding-bottom: 1.4rem;
}

.group-list {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.day-card {
  display: flex;
  flex-direction: column;
  gap: 0.7rem;
}

.day-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.45rem;
  padding-bottom: 0.55rem;
  border-bottom: 1px solid #e2e8f0;
}

.day-date-wrap {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 0.45rem;
  min-width: 0;
}

.day-date {
  font-size: var(--elder-scale-title);
  font-weight: 700;
  color: var(--elder-text-primary);
  font-variant-numeric: tabular-nums;
}

.day-weekday {
  font-size: var(--elder-scale-body);
  font-weight: 600;
  color: var(--elder-brand-text);
}

.shift-list {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
}

.shift-item {
  padding: 0.75rem 0.85rem;
  border-radius: 12px;
  background-color: #f8fafc;
  border: 1px solid #e2e8f0;
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.shift-top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem 0.6rem;
}

.shift-main {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 0.4rem 0.65rem;
  min-width: 0;
}

.shift-name {
  font-size: var(--elder-scale-body);
  font-weight: 700;
  color: var(--elder-text-primary);
}

.shift-time {
  font-size: var(--elder-scale-small);
  font-weight: 600;
  color: var(--elder-text-secondary);
  font-variant-numeric: tabular-nums;
}

.shift-bottom {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.3rem 0.65rem;
  font-size: var(--elder-scale-small);
}

.shift-quota {
  font-weight: 600;
  color: var(--elder-brand-text);
  font-variant-numeric: tabular-nums;
}

.shift-community {
  color: var(--elder-text-muted);
}
</style>
