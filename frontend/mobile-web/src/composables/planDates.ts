export function planDates(start: string, frequency: 'once' | 'daily' | 'weekly', count: number, days: number[]) {
  if (frequency === 'once') return [start];
  const first = Date.parse(start + 'T00:00:00Z');
  const result: string[] = [];
  if (!Number.isFinite(first) || !Number.isInteger(count) || count < 2 || count > 24) return result;
  for (let offset = 0; offset <= 90 && result.length < count; offset++) {
    const date = new Date(first + offset * 86400000);
    if (frequency === 'daily' || days.includes(date.getUTCDay())) result.push(date.toISOString().slice(0, 10));
  }
  return result;
}
