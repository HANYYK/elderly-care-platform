import type { PageResult, StaffQueryParams, StaffVO } from '@shared/index';
import { http } from './http';

export function pageStaffApi(params?: StaffQueryParams) {
  return http.get<PageResult<StaffVO>>('/staff', { params });
}
