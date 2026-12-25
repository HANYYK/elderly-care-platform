const NON_TEXT_INPUT_TYPES = new Set([
  'button',
  'submit',
  'reset',
  'checkbox',
  'radio',
  'file',
  'range',
  'color',
  'image',
  'hidden',
]);

export function isEditableElement(el: Element | null): el is HTMLElement {
  if (!el || !(el instanceof HTMLElement)) return false;
  if (el.isContentEditable) return true;
  const tag = el.tagName;
  if (tag === 'TEXTAREA' || tag === 'SELECT') return true;
  if (tag === 'INPUT') {
    const type = (el.getAttribute('type') || 'text').toLowerCase();
    return !NON_TEXT_INPUT_TYPES.has(type);
  }
  return false;
}

/**
 * 复位外层页面滚动，修复 iOS Safari 关闭软键盘后视觉与点击热区错位的问题
 */
export function resetViewportScroll(): void {
  if (typeof window === 'undefined') return;
  try {
    if (window.scrollY !== 0 || window.scrollX !== 0) {
      window.scrollTo(0, 0);
    }
    if (document.documentElement.scrollTop !== 0) {
      document.documentElement.scrollTop = 0;
    }
    if (document.body && document.body.scrollTop !== 0) {
      document.body.scrollTop = 0;
    }
  } catch {
    // 忽略极端浏览器环境异常
  }
}

/**
 * 在弹出居中确认框或提交表单前主动收起软键盘，避免 iOS Safari 键盘动画吞掉点击
 */
export async function dismissKeyboard(): Promise<void> {
  if (typeof document === 'undefined') return;
  const active = document.activeElement;
  if (!isEditableElement(active)) return;
  active.blur();
  await new Promise<void>((resolve) => {
    window.setTimeout(() => {
      resetViewportScroll();
      resolve();
    }, 80);
  });
}

/**
 * 统一管理移动端视口高度（--app-height）与软键盘抬起偏移（--keyboard-inset），
 * 兼顾 iOS Safari、Android Chrome/国产浏览器、鸿蒙与微信内置浏览器。
 */
export function setupMobileViewport(): () => void {
  if (typeof window === 'undefined' || typeof document === 'undefined') {
    return () => {};
  }

  const root = document.documentElement;
  let focusScrollTimer: number | null = null;
  let blurResetTimer: number | null = null;
  let blurFollowupTimer: number | null = null;

  const syncMetrics = () => {
    const vv = window.visualViewport;
    const layoutHeight = window.innerHeight || root.clientHeight || 0;
    const visibleHeight = vv ? Math.round(vv.height) : layoutHeight;
    const offsetTop = vv ? Math.round(vv.offsetTop) : 0;

    if (visibleHeight > 0) {
      root.style.setProperty('--app-height', `${visibleHeight}px`);
    }

    const keyboardInset = Math.max(0, Math.round(layoutHeight - visibleHeight - offsetTop));
    const editableFocused = isEditableElement(document.activeElement);
    // 仅在输入控件聚焦且可视区域显著收缩时视为软键盘展开（过滤 Safari 地址栏显隐 ~60-90px）
    const isKeyboardOpen = editableFocused && keyboardInset > 120;

    root.classList.toggle('is-keyboard-open', isKeyboardOpen);
    root.style.setProperty('--keyboard-inset', isKeyboardOpen ? `${keyboardInset}px` : '0px');
  };

  const handleFocusIn = (event: FocusEvent) => {
    if (blurResetTimer !== null) {
      window.clearTimeout(blurResetTimer);
      blurResetTimer = null;
    }
    if (blurFollowupTimer !== null) {
      window.clearTimeout(blurFollowupTimer);
      blurFollowupTimer = null;
    }
    const target = event.target as Element | null;
    if (!isEditableElement(target)) return;

    syncMetrics();
    if (focusScrollTimer !== null) {
      window.clearTimeout(focusScrollTimer);
    }
    focusScrollTimer = window.setTimeout(() => {
      syncMetrics();
      if (document.activeElement === target) {
        try {
          target.scrollIntoView({ block: 'center', inline: 'nearest', behavior: 'smooth' });
        } catch {
          target.scrollIntoView(false);
        }
      }
    }, 260);
  };

  const handleFocusOut = () => {
    if (blurResetTimer !== null) {
      window.clearTimeout(blurResetTimer);
    }
    if (blurFollowupTimer !== null) {
      window.clearTimeout(blurFollowupTimer);
    }
    blurResetTimer = window.setTimeout(() => {
      if (!isEditableElement(document.activeElement)) {
        resetViewportScroll();
        syncMetrics();
      }
    }, 120);
    blurFollowupTimer = window.setTimeout(() => {
      if (!isEditableElement(document.activeElement)) {
        resetViewportScroll();
        syncMetrics();
      }
    }, 320);
  };

  const handleOrientationChange = () => {
    window.setTimeout(() => {
      resetViewportScroll();
      syncMetrics();
    }, 180);
  };

  syncMetrics();

  const vv = window.visualViewport;
  vv?.addEventListener('resize', syncMetrics);
  vv?.addEventListener('scroll', syncMetrics);
  window.addEventListener('resize', syncMetrics);
  window.addEventListener('orientationchange', handleOrientationChange);
  document.addEventListener('focusin', handleFocusIn, true);
  document.addEventListener('focusout', handleFocusOut, true);

  return () => {
    if (focusScrollTimer !== null) window.clearTimeout(focusScrollTimer);
    if (blurResetTimer !== null) window.clearTimeout(blurResetTimer);
    if (blurFollowupTimer !== null) window.clearTimeout(blurFollowupTimer);
    vv?.removeEventListener('resize', syncMetrics);
    vv?.removeEventListener('scroll', syncMetrics);
    window.removeEventListener('resize', syncMetrics);
    window.removeEventListener('orientationchange', handleOrientationChange);
    document.removeEventListener('focusin', handleFocusIn, true);
    document.removeEventListener('focusout', handleFocusOut, true);
    root.classList.remove('is-keyboard-open');
    root.style.removeProperty('--keyboard-inset');
  };
}
