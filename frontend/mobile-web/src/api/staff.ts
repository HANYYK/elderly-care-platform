import type {
  PageResult,
  StaffQueryParams,
  StaffScheduleQueryParams,
  StaffScheduleVO,
  StaffVO,
} from '@shared/index';
import { http } from './http';

export function pageStaffApi(params?: StaffQueryParams) {
  return http.get<PageResult<StaffVO>>('/staff', { params });
}

/** 仅查询当前登录服务人员本人排班（后端按登录身份强制隔离，不传 staffId / communityId） */
export function pageMySchedulesApi(
  params?: Omit<StaffScheduleQueryParams, 'staffId' | 'communityId'>,
) {
  return http.get<PageResult<StaffScheduleVO>>('/staff/schedules', { params });
}
