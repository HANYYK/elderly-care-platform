import type {
  BusinessDashboard,
  CommunityCreateRequest,
  CommunityInfo,
  DashboardOverview,
  HealthStatus,
  PageResult,
  PermissionVO,
  RoleVO,
  UserCreateRequest,
  UserUpdateRequest,
  UserVO,
} from '@shared/index';
import { http } from './http';

export function getHealthApi() {
  return http.get<HealthStatus>('/health');
}

export function getDashboardOverviewApi() {
  return http.get<DashboardOverview>('/dashboard/overview');
}

export function getBusinessDashboardApi(communityId?: number) {
  return http.get<BusinessDashboard>('/dashboard/business', {
    params: communityId != null ? { communityId } : undefined,
  });
}

export interface UserQueryParams {
  pageNum: number;
  pageSize: number;
  keyword?: string;
  status?: number;
  roleCode?: string;
  communityId?: number;
}

export function pageUsersApi(params: UserQueryParams) {
  return http.get<PageResult<UserVO>>('/system/users', { params });
}

export function createUserApi(data: UserCreateRequest) {
  return http.post<number>('/system/users', data);
}

export function updateUserApi(id: number, data: UserUpdateRequest) {
  return http.put<void>(`/system/users/${id}`, data);
}

export function updateUserStatusApi(id: number, status: number) {
  return http.patch<void>(`/system/users/${id}/status`, { status });
}

export function deleteUserApi(id: number) {
  return http.delete<void>(`/system/users/${id}`);
}

export function listRolesApi() {
  return http.get<RoleVO[]>('/system/roles');
}

export function assignRolePermissionsApi(roleId: number, permissionIds: number[]) {
  return http.put<void>(`/system/roles/${roleId}/permissions`, { permissionIds });
}

export function listPermissionsApi() {
  return http.get<PermissionVO[]>('/system/permissions');
}

export function listCommunitiesApi() {
  return http.get<CommunityInfo[]>('/system/communities');
}

export function createCommunityApi(data: CommunityCreateRequest) {
  return http.post<CommunityInfo>('/system/communities', data);
}
