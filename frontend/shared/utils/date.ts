/** 获取本地当日 YYYY-MM-DD 字符串 */
export function formatTodayYmd(): string {
  const d = new Date();
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

/** 班次编码转中文简短标签 */
export function shiftShortLabel(slot?: string | null): string {
  if (slot === 'MORNING') return '上午';
  if (slot === 'AFTERNOON') return '下午';
  if (slot === 'EVENING') return '晚间';
  return slot || '';
}
