/**
 * 校验并解析登录后的安全站内跳转路径，阻断开放重定向（//evil.com / http://...）及参数数组异常
 */
export function resolveSafeRedirect(
  raw: unknown,
  fallback: string,
  options?: { allowPrefix?: string; disallowPrefix?: string },
): string {
  if (typeof raw !== 'string') {
    return fallback;
  }
  const trimmed = raw.trim();
  if (!trimmed.startsWith('/') || trimmed.startsWith('//') || trimmed.startsWith('/\\')) {
    return fallback;
  }
  if (trimmed === '/login' || trimmed.startsWith('/login?') || trimmed.startsWith('/login/')) {
    return fallback;
  }
  if (options?.allowPrefix && !trimmed.startsWith(options.allowPrefix)) {
    return fallback;
  }
  if (options?.disallowPrefix && trimmed.startsWith(options.disallowPrefix)) {
    return fallback;
  }
  return trimmed;
}
