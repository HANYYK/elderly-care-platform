import type {
  ElderProfileCreateRequest,
  ElderProfileQueryParams,
  ElderProfileUpdateRequest,
  ElderProfileVO,
  PageResult,
} from '@shared/index';
import { http } from './http';

export function pageEldersApi(params: ElderProfileQueryParams) {
  return http.get<PageResult<ElderProfileVO>>('/elders', { params });
}

export function getElderApi(id: number) {
  return http.get<ElderProfileVO>(`/elders/${id}`);
}

export function createElderApi(data: ElderProfileCreateRequest) {
  return http.post<number>('/elders', data);
}

export function updateElderApi(id: number, data: ElderProfileUpdateRequest) {
  return http.put<void>(`/elders/${id}`, data);
}

export function deleteElderApi(id: number) {
  return http.delete<void>(`/elders/${id}`);
}

export function exportEldersCsvApi(purpose:string, params: Omit<ElderProfileQueryParams, 'pageNum' | 'pageSize'>) {
  return http.getBlob('/elders/export', { params, headers:{'X-Export-Purpose':purpose} });
}
