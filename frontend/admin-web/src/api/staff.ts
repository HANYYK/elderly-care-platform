import type {
  PageResult,
  ServiceSkillCreateRequest,
  ServiceSkillUpdateRequest,
  ServiceSkillVO,
  StaffCreateRequest,
  StaffQueryParams,
  StaffSkillReplaceRequest,
  StaffSkillVO,
  StaffUpdateRequest,
  StaffVO,
} from '@shared/index';
import { http } from './http';

export function pageStaffApi(params: StaffQueryParams) {
  return http.get<PageResult<StaffVO>>('/staff', { params });
}

export function getStaffDetailApi(id: number) {
  return http.get<StaffVO>(`/staff/${id}`);
}

export function createStaffApi(data: StaffCreateRequest) {
  return http.post<number>('/staff', data);
}

export function updateStaffApi(id: number, data: StaffUpdateRequest) {
  return http.put<void>(`/staff/${id}`, data);
}

export function updateStaffStatusApi(id: number, serviceStatus: string) {
  return http.patch<void>(`/staff/${id}/status`, { serviceStatus });
}

export function replaceStaffSkillsApi(id: number, data: StaffSkillReplaceRequest) {
  return http.put<StaffSkillVO[]>(`/staff/${id}/skills`, data);
}

export function listServiceSkillsApi(params?: { includeDisabled?: boolean; keyword?: string }) {
  return http.get<ServiceSkillVO[]>('/staff/skills', { params });
}

export function createServiceSkillApi(data: ServiceSkillCreateRequest) {
  return http.post<number>('/staff/skills', data);
}

export function updateServiceSkillApi(id: number, data: ServiceSkillUpdateRequest) {
  return http.put<void>(`/staff/skills/${id}`, data);
}

export function deleteServiceSkillApi(id: number) {
  return http.delete<void>(`/staff/skills/${id}`);
}
