import type { NotificationQueryParams, NotificationVO, PageResult } from '@shared/index';
import { http } from './http';

/** 分页查询当前用户站内通知 */
export function pageNotificationsApi(params: NotificationQueryParams) {
  return http.get<PageResult<NotificationVO>>('/notifications', { params });
}

/** 查询当前用户未读通知数量 */
export function getUnreadCountApi() {
  return http.get<number>('/notifications/unread-count');
}

/** 标记单条通知为已读 */
export function markNotificationReadApi(id: number) {
  return http.put<NotificationVO>(`/notifications/${id}/read`);
}

/** 一键标记全部未读通知为已读 */
export function markAllNotificationsReadApi() {
  return http.put<number>('/notifications/read-all');
}
