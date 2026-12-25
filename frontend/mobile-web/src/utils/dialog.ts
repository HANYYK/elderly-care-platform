import { showConfirmDialog, showDialog, type DialogOptions } from 'vant';
import { dismissKeyboard } from '@/composables/useMobileViewport';

function getPortPrimaryColor(): string {
  if (typeof document !== 'undefined' && document.documentElement.dataset.port === 'family') {
    return '#1d4ed8';
  }
  return '#0f766e';
}

/**
 * 移动端统一确认弹窗：
 * 1. 先收起软键盘并复位视口，防止 iOS Safari 弹窗按钮热区偏移导致“点击没反应”
 * 2. 强制挂载至 body 并开启 closeOnPopstate（支持 Android 返回键关闭）
 * 3. 默认跟随当前角色端口主色
 */
export async function openConfirmDialog(options: DialogOptions): Promise<string | undefined> {
  await dismissKeyboard();
  return showConfirmDialog({
    teleport: 'body',
    closeOnPopstate: true,
    lockScroll: true,
    confirmButtonColor: getPortPrimaryColor(),
    ...options,
  });
}

export async function openAlertDialog(options: DialogOptions): Promise<string | undefined> {
  await dismissKeyboard();
  return showDialog({
    teleport: 'body',
    closeOnPopstate: true,
    lockScroll: true,
    confirmButtonColor: getPortPrimaryColor(),
    ...options,
  });
}
