import type {
  PageResult,
  StaffScheduleBatchRequest,
  StaffScheduleBatchResponse,
  StaffScheduleCreateRequest,
  StaffScheduleQueryParams,
  StaffScheduleUpdateRequest,
  StaffScheduleVO,
} from '@shared/index';
import { http } from './http';

export function pageSchedulesApi(params: StaffScheduleQueryParams) {
  return http.get<PageResult<StaffScheduleVO>>('/staff/schedules', { params });
}

export function createScheduleApi(data: StaffScheduleCreateRequest) {
  return http.post<number>('/staff/schedules', data);
}

export function updateScheduleApi(id: number, data: StaffScheduleUpdateRequest) {
  return http.put<void>(`/staff/schedules/${id}`, data);
}

export function deleteScheduleApi(id: number) {
  return http.delete<void>(`/staff/schedules/${id}`);
}

export function batchCreateSchedulesApi(data: StaffScheduleBatchRequest) {
  return http.post<StaffScheduleBatchResponse>('/staff/schedules/batch', data);
}
