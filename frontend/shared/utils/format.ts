/** 将后端返回的 ISO 时间格式化为 "YYYY-MM-DD HH:mm"，空值显示 "-" */
export function formatDateTime(v?: string | null, withYear = true): string {
  if (!v) return '-';
  const s = v.replace('T', ' ').slice(0, 16);
  return withYear ? s : s.slice(5);
}
