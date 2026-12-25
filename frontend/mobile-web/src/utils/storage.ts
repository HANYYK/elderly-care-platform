const memoryStore = new Map<string, string>();

/**
 * 安全读取本地存储：兼容 iOS Safari 无痕模式或禁用存储的内置 WebView
 */
export function safeGetItem(key: string): string {
  try {
    const val = window.localStorage.getItem(key);
    if (val !== null) return val;
  } catch {
    // 降级到内存存储
  }
  return memoryStore.get(key) ?? '';
}

export function safeSetItem(key: string, value: string): void {
  memoryStore.set(key, value);
  try {
    window.localStorage.setItem(key, value);
  } catch {
    // 无痕或存储受限时保留内存副本，避免抛异常中断页面
  }
}

export function safeRemoveItem(key: string): void {
  memoryStore.delete(key);
  try {
    window.localStorage.removeItem(key);
  } catch {
    // 忽略受限环境异常
  }
}
