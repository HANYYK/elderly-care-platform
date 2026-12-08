import type {
  EmergencyEventVO,
  EmergencyQueryParams,
  EmergencyResolveRequest,
  PageResult,
} from '@shared/index';
import { http } from './http';

/** 管理端分页查询紧急事件（未结案按严重程度优先排序） */
export function pageEmergenciesApi(params: EmergencyQueryParams) {
  return http.get<PageResult<EmergencyEventVO>>('/emergencies', { params });
}

/** 查询紧急事件详情 */
export function getEmergencyDetailApi(id: number) {
  return http.get<EmergencyEventVO>(`/emergencies/${id}`);
}

/** 受理紧急事件（REPORTED/DISPATCHED -> PROCESSING） */
export function handleEmergencyApi(id: number) {
  return http.put<EmergencyEventVO>(`/emergencies/${id}/handle`);
}

/** 结案紧急事件（PROCESSING -> RESOLVED/FALSE_ALARM） */
export function resolveEmergencyApi(id: number, data: EmergencyResolveRequest) {
  return http.put<EmergencyEventVO>(`/emergencies/${id}/resolve`, data);
}
