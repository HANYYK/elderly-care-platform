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

/** 养老业务运营看板 KPI 指标 */
export interface BusinessDashboardKpi {
  monthOrderCount: number;
  monthCompletedCount: number;
  pendingOrderCount: number;
  avgSatisfaction: number | null;
  orderGrowthRate: number | null;
}

/** 近 30 天每日订单趋势项 */
export interface OrderTrendItem {
  date: string;
  total: number;
  completed: number;
}

/** 服务类型订单分布项 */
export interface CategoryDistributionItem {
  category: string;
  label: string;
  count: number;
}

/** 服务人员负荷 Top 5 项 */
export interface StaffLoadTopItem {
  staffId: number;
  staffName: string;
  orderCount: number;
  avgRating: number | null;
}

/** 满意度 1-5 星分布桶 */
export interface SatisfactionDistributionItem {
  score: number;
  count: number;
}

/** 社区运营对比项（仅 AREA_ADMIN 返回） */
export interface CommunityComparisonItem {
  communityId: number;
  communityName: string;
  orderCount: number;
  completedCount: number;
  avgSatisfaction: number | null;
}

/** 待办订单预览项 */
export interface PendingOrderPreviewItem {
  orderId: number;
  orderNo: string;
  elderName: string;
  serviceItemName: string;
  createTime: string;
}

/** 待办预览分组 */
export interface PendingPreviewGroup {
  reviews: PendingOrderPreviewItem[];
  dispatches: PendingOrderPreviewItem[];
}

/** 养老业务运营看板聚合响应 */
export interface BusinessDashboard {
  kpi: BusinessDashboardKpi;
  orderTrend: OrderTrendItem[];
  categoryDistribution: CategoryDistributionItem[];
  staffLoadTop: StaffLoadTopItem[];
  satisfactionDistribution: SatisfactionDistributionItem[];
  communityComparison?: CommunityComparisonItem[];
  pendingPreview: PendingPreviewGroup;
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

/** 区域管理员新建社区请求体 */
export interface CommunityCreateRequest {
  communityName: string;
  province?: string;
  city?: string;
  district?: string;
  address?: string;
  contactName?: string;
  contactPhone?: string;
  remark?: string;
}

/** 站内通知查询参数 */
export interface NotificationQueryParams {
  pageNum: number;
  pageSize: number;
  isRead?: 0 | 1;
  notifyType?: string;
}

/** 站内通知展示对象 */
export interface NotificationVO {
  id: number;
  notifyType: 'ORDER' | 'DISPATCH' | 'EMERGENCY' | 'SYSTEM' | string;
  notifyTypeLabel: string;
  title: string;
  content: string;
  bizId: number | null;
  isRead: number;
  readTime: string | null;
  createTime: string;
}

/** 操作审计日志分页查询参数 */
export interface OperationLogQueryParams {
  pageNum: number;
  pageSize: number;
  module?: string;
  action?: string;
  username?: string;
  dateFrom?: string;
  dateTo?: string;
  success?: 0 | 1;
}

/** 操作审计日志展示对象 */
export interface OperationLogVO {
  id: number;
  module: string;
  action: string;
  username: string | null;
  realName: string | null;
  requestUri: string;
  requestMethod: string;
  ip: string | null;
  success: number;
  errorMsg: string | null;
  costMs: number;
  createTime: string;
}
