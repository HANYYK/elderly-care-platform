import axios, { type AxiosRequestConfig } from 'axios';
import { showFailToast } from 'vant';
import type { Result } from '@shared/index';

const MOBILE_TOKEN_KEY = 'yilin_mobile_token';

export function getMobileToken(): string {
  return localStorage.getItem(MOBILE_TOKEN_KEY) ?? '';
}

export function setMobileToken(token: string): void {
  localStorage.setItem(MOBILE_TOKEN_KEY, token);
}

export function clearMobileToken(): void {
  localStorage.removeItem(MOBILE_TOKEN_KEY);
}

let unauthorizedHandler: (() => void) | null = null;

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
    if (token) {
      config.headers = config.headers ?? {};
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => Promise.reject(error),
);

service.interceptors.response.use(
  (response) => {
    const res = response.data as Result<unknown>;
    if (res && typeof res.code === 'number' && res.code !== 200) {
      showFailToast(res.message || '操作未成功');
      return Promise.reject(new Error(res.message || '操作未成功'));
    }
    return res as never;
  },
  (error) => {
    const status = error.response?.status as number | undefined;
    const message =
      (error.response?.data as { message?: string } | undefined)?.message ||
      error.message ||
      '网络开小差了，请稍后再试';

    if (status === 401) {
      clearMobileToken();
      unauthorizedHandler?.();
      showFailToast('登录已过期，请重新登录');
    } else if (status === 403) {
      showFailToast('当前账号暂无权限查看');
    } else {
      showFailToast(message);
    }
    return Promise.reject(new Error(message));
  },
);

export const http = {
  get<T>(url: string, config?: AxiosRequestConfig): Promise<Result<T>> {
    return service.get(url, config);
  },
  post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<Result<T>> {
    return service.post(url, data, config);
  },
  put<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<Result<T>> {
    return service.put(url, data, config);
  },
  delete<T>(url: string, config?: AxiosRequestConfig): Promise<Result<T>> {
    return service.delete(url, config);
  },
  getBlob(url: string, config?: AxiosRequestConfig): Promise<Blob> {
    return service.get(url, { ...config, responseType: 'blob' }) as unknown as Promise<Blob>;
  },
};
