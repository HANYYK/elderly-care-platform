const HTML_ESCAPE_MAP: Record<string, string> = {
  '&': '&amp;',
  '<': '&lt;',
  '>': '&gt;',
  '"': '&quot;',
  "'": '&#39;',
};

/** 对动态文本进行 HTML 实体转义，防止 ECharts HTML Tooltip 等场景触发 XSS */
export function escapeHtml(raw: unknown): string {
  const str = raw === null || raw === undefined ? '' : String(raw);
  return str.replace(/[&<>"']/g, (ch) => HTML_ESCAPE_MAP[ch] ?? ch);
}

/** 清洗电话号码字符串，仅保留安全拨号字符 */
export function sanitizeTel(raw?: string | null): string {
  if (!raw) return '';
  return raw.replace(/[^\d+\-*#]/g, '');
}
