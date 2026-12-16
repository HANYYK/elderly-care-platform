import type { PageResult, Result } from '../types/api';
import type { NotificationQueryParams, NotificationVO } from '../types/system';

export interface NotificationHttpClient {
  get<T>(url: string, config?: { params?: unknown }): Promise<Result<T>>;
  put<T>(url: string, data?: unknown): Promise<Result<T>>;
}

export function createNotificationApi(http: NotificationHttpClient) {
  return {
    pageNotificationsApi(params: NotificationQueryParams) {
      return http.get<PageResult<NotificationVO>>('/notifications', { params });
    },
    getUnreadCountApi() {
      return http.get<number>('/notifications/unread-count');
    },
    markNotificationReadApi(id: number) {
      return http.put<NotificationVO>(`/notifications/${id}/read`);
    },
    markAllNotificationsReadApi() {
      return http.put<number>('/notifications/read-all');
    },
  };
}
