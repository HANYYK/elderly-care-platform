import axios, { type AxiosRequestConfig } from 'axios';
import { showFailToast } from 'vant';
import type { Result } from '@shared/index';
import { safeGetItem, safeRemoveItem, safeSetItem } from '@/utils/storage';

export interface MobileRequestConfig extends AxiosRequestConfig {
  /** 静默错误提示，交由调用方自行处理（如预约时段重叠二次确认） */
  silentError?: boolean;
}

const MOBILE_TOKEN_KEY = 'yilin_mobile_token';

export function getMobileToken(): string {
  return safeGetItem(MOBILE_TOKEN_KEY);
}

export function setMobileToken(token: string): void {
  safeSetItem(MOBILE_TOKEN_KEY, token);
}

export function clearMobileToken(): void {
  safeRemoveItem(MOBILE_TOKEN_KEY);
}

let unauthorizedHandler: (() => void) | null = null;
let handlingUnauthorized = false;

export function registerMobileUnauthorizedHandler(handler: () => void): void {
  unauthorizedHandler = handler;
}

const service = axios.create({
  baseURL: '/api/v1',
  timeout: 15000,
});

service.interceptors.request.use(
  (config) => {
    const token = getMobileToken();
    config.headers = config.headers ?? {};
    if (token && !config.headers.Authorization) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => Promise.reject(error),
);

service.interceptors.response.use(
  (response) => {
    if (response.config.responseType === 'blob') {
      return response.data as never;
    }
    const res = response.data as Result<unknown>;
    const reqConfig = response.config as MobileRequestConfig;
    if (res && typeof res.code === 'number' && res.code !== 200) {
      if (!reqConfig.silentError) {
        showFailToast(res.message || '操作未成功');
      }
      return Promise.reject(new Error(res.message || '操作未成功'));
    }
    return res as never;
  },
  async (error) => {
    const status = error.response?.status as number | undefined;
    const reqConfig = (error.config ?? {}) as MobileRequestConfig;
    const reqUrl = (reqConfig.url as string | undefined) ?? '';
    let message =
      (error.response?.data as { message?: string } | undefined)?.message ||
      error.message ||
      '网络开小差了，请稍后再试';

    if (error.response?.data instanceof Blob) {
      try {
        const text = await error.response.data.text();
        const parsed = JSON.parse(text) as { message?: string };
        if (parsed?.message) {
          message = parsed.message;
        }
      } catch {
        // 无法解析 JSON 时保留默认错误提示
      }
    }

    if (
      (status === 401 && (reqUrl.includes('/auth/login') || reqUrl.includes('/auth/logout'))) ||
      (status === 403 && reqUrl.includes('/auth/login'))
    ) {
      return Promise.reject(new Error(message));
    }

    if (status === 401) {
      if (!handlingUnauthorized) {
        handlingUnauthorized = true;
        clearMobileToken();
        unauthorizedHandler?.();
        showFailToast('登录已过期，请重新登录');
        window.setTimeout(() => {
          handlingUnauthorized = false;
        }, 1200);
      }
    } else if (status === 403) {
      if (!reqConfig.silentError) {
        showFailToast(message || '当前账号暂无权限查看');
      }
    } else if (!reqConfig.silentError) {
      showFailToast(message);
    }
    return Promise.reject(new Error(message));
  },
);

export const http = {
  get<T>(url: string, config?: MobileRequestConfig): Promise<Result<T>> {
    return service.get(url, config);
  },
  post<T>(url: string, data?: unknown, config?: MobileRequestConfig): Promise<Result<T>> {
    return service.post(url, data, config);
  },
  put<T>(url: string, data?: unknown, config?: MobileRequestConfig): Promise<Result<T>> {
    return service.put(url, data, config);
  },
  delete<T>(url: string, config?: MobileRequestConfig): Promise<Result<T>> {
    return service.delete(url, config);
  },
  getBlob(url: string, config?: MobileRequestConfig): Promise<Blob> {
    return service.get(url, { ...config, responseType: 'blob' }) as unknown as Promise<Blob>;
  },
};
