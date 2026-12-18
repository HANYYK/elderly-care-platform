import axios, { type AxiosRequestConfig } from 'axios';
import { ElMessage } from 'element-plus';
import type { Result } from '@shared/index';

const TOKEN_STORAGE_KEY = 'yilin_admin_token';

export function getAdminToken(): string {
  return localStorage.getItem(TOKEN_STORAGE_KEY) ?? '';
}

export function setAdminToken(token: string): void {
  localStorage.setItem(TOKEN_STORAGE_KEY, token);
}

export function clearAdminToken(): void {
  localStorage.removeItem(TOKEN_STORAGE_KEY);
}

let unauthorizedHandler: (() => void) | null = null;
let handlingUnauthorized = false;

export function registerUnauthorizedHandler(handler: () => void): void {
  unauthorizedHandler = handler;
}

export function resetUnauthorizedState(): void {
  handlingUnauthorized = false;
}

const service = axios.create({
  baseURL: '/api/v1',
  timeout: 15000,
});

service.interceptors.request.use(
  (config) => {
    const token = getAdminToken();
    config.headers = config.headers ?? {};
    // 保留显式传入的 overrideToken（如端拦截强制吊销请求）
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
    if (res && typeof res.code === 'number' && res.code !== 200) {
      ElMessage.error(res.message || '请求处理失败');
      return Promise.reject(new Error(res.message || '请求处理失败'));
    }
    return res as never;
  },
  async (error) => {
    const status = error.response?.status as number | undefined;
    const reqUrl = (error.config?.url as string | undefined) ?? '';
    let message =
      (error.response?.data as { message?: string } | undefined)?.message ||
      error.message ||
      '网络异常，请稍后重试';

    // 流式导出（responseType: 'blob'）异常时，响应体为包装成 Blob 的 JSON 错误信息
    if (error.response?.data instanceof Blob) {
      try {
        const text = await error.response.data.text();
        const parsed = JSON.parse(text) as { message?: string };
        if (parsed?.message) {
          message = parsed.message;
        }
      } catch {
        // 无法解析为 JSON 时保留默认错误消息
      }
    }

    if (status === 401 && (reqUrl.includes('/auth/login') || reqUrl.includes('/auth/logout'))) {
      return Promise.reject(new Error(message));
    }

    if (status === 401) {
      if (!handlingUnauthorized) {
        handlingUnauthorized = true;
        clearAdminToken();
        unauthorizedHandler?.();
        ElMessage.error(message || '登录状态已失效，请重新登录');
        window.setTimeout(() => {
          handlingUnauthorized = false;
        }, 1200);
      }
    } else if (status === 403) {
      ElMessage.error(message || '当前账号无权执行该操作');
    } else {
      ElMessage.error(message);
    }
    return Promise.reject(new Error(message));
  },
);

export const http = {
  get<T>(url: string, config?: AxiosRequestConfig): Promise<Result<T>> {
    return service.get(url, config);
  },
  getBlob(url: string, config?: AxiosRequestConfig): Promise<Blob> {
    return service.get<Blob, Blob>(url, { ...config, responseType: 'blob' });
  },
  post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<Result<T>> {
    return service.post(url, data, config);
  },
  put<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<Result<T>> {
    return service.put(url, data, config);
  },
  patch<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<Result<T>> {
    return service.patch(url, data, config);
  },
  delete<T>(url: string, config?: AxiosRequestConfig): Promise<Result<T>> {
    return service.delete(url, config);
  },
};
