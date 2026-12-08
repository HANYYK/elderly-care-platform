import type {
  PageResult,
  ServiceItemCreateRequest,
  ServiceItemQueryParams,
  ServiceItemStatusResponse,
  ServiceItemUpdateRequest,
  ServiceItemVO,
  SkillOptionVO,
} from '@shared/index';
import { http } from './http';

export function pageServiceItemsApi(params: ServiceItemQueryParams) {
  return http.get<PageResult<ServiceItemVO>>('/service-items/page', { params });
}

export function listServiceSkillOptionsApi() {
  return http.get<SkillOptionVO[]>('/service-items/skills');
}

export function createServiceItemApi(data: ServiceItemCreateRequest) {
  return http.post<number>('/service-items', data);
}

export function updateServiceItemApi(id: number, data: ServiceItemUpdateRequest) {
  return http.put<void>(`/service-items/${id}`, data);
}

export function updateServiceItemStatusApi(id: number, status: number) {
  return http.patch<ServiceItemStatusResponse>(`/service-items/${id}/status`, { status });
}

export function deleteServiceItemApi(id: number) {
  return http.delete<void>(`/service-items/${id}`);
}
