/** 系统管理看板概览统计 */
export interface RoleDistributionItem {
  roleCode: string;
  roleName: string;
  count: number;
}

export interface RecentLogItem {
  id: number;
  username: string;
  module: string;
  action: string;
  requestMethod: string;
  requestUri: string;
  costMs: number;
  success: number;
  createTime: string;
}

export interface DashboardOverview {
  totalUsers: number;
  activeUsers: number;
  totalRoles: number;
  totalCommunities: number;
  totalPermissions: number;
  roleDistribution: RoleDistributionItem[];
  recentLogs: RecentLogItem[];
}

/** 用户列表与详情展示对象 */
export interface UserVO {
  id: number;
  username: string;
  realName: string;
  phone: string | null;
  gender: number;
  communityId: number | null;
  communityName: string;
  userType: string;
  status: number;
  lastLoginTime: string | null;
  createTime: string;
  roleIds: number[];
  roleCodes: string[];
  roleNames: string[];
}

/** 新增用户请求体 */
export interface UserCreateRequest {
  username: string;
  password: string;
  realName: string;
  phone?: string;
  gender?: number;
  communityId: number | null;
  userType: string;
  status?: number;
  roleIds: number[];
}

/** 修改用户请求体 */
export interface UserUpdateRequest {
  realName: string;
  phone?: string;
  gender?: number;
  communityId: number | null;
  userType: string;
  status?: number;
  password?: string;
  roleIds: number[];
}

/** 角色展示对象 */
export interface RoleVO {
  id: number;
  roleCode: string;
  roleName: string;
  dataScope: string;
  description: string | null;
  isBuiltin: number;
  status: number;
  userCount: number;
  permissionIds: number[];
  createTime: string;
}

/** 权限字典展示对象 */
export interface PermissionVO {
  id: number;
  parentId: number;
  permCode: string;
  permName: string;
  permType: 'MENU' | 'BUTTON' | 'API';
  routePath: string | null;
  sortOrder: number;
  status: number;
}

/** 社区基础信息 */
export interface CommunityInfo {
  id: number;
  communityCode: string;
  communityName: string;
  province: string;
  city: string;
  district: string;
  address: string;
  contactName: string;
  contactPhone: string;
  status: number;
  remark: string | null;
}
