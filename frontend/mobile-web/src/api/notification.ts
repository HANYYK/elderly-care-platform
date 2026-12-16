import { createNotificationApi } from '@shared/index';
import { http } from './http';

export const {
  pageNotificationsApi,
  getUnreadCountApi,
  markNotificationReadApi,
  markAllNotificationsReadApi,
} = createNotificationApi(http);
