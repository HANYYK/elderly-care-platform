/** 系统核心角色编码 */
export enum RoleCode {
  AREA_ADMIN = 'AREA_ADMIN',
  DISPATCHER = 'DISPATCHER',
  WORKER = 'WORKER',
  ELDER = 'ELDER',
  FAMILY = 'FAMILY',
}

export const RoleLabelMap: Record<string, string> = {
  AREA_ADMIN: '区域管理员',
  DISPATCHER: '社区调度员',
  WORKER: '上门服务人员',
  ELDER: '老年用户',
  FAMILY: '家属用户',
};

export const DataScopeLabelMap: Record<string, string> = {
  ALL: '全平台',
  COMMUNITY: '本社区',
  COMMUNITY_SET: '绑定社区集合',
  SELF: '仅本人',
  FAMILY_ELDER: '已绑定老人',
};

/** 养老服务订单全生命周期状态 */
export enum OrderStatus {
  PAUSED = 'PAUSED',
  PENDING_REVIEW = 'PENDING_REVIEW',
  REVIEW_REJECTED = 'REVIEW_REJECTED',
  PENDING_DISPATCH = 'PENDING_DISPATCH',
  DISPATCHED = 'DISPATCHED',
  ACCEPTED = 'ACCEPTED',
  IN_SERVICE = 'IN_SERVICE',
  PENDING_CONFIRM = 'PENDING_CONFIRM',
  COMPLETED = 'COMPLETED',
  EVALUATED = 'EVALUATED',
  CANCELLED = 'CANCELLED',
}

export const OrderStatusLabelMap: Record<string, string> = {
  PAUSED: '周期已暂停',
  PENDING_REVIEW: '待审核',
  REVIEW_REJECTED: '审核驳回',
  PENDING_DISPATCH: '待派单',
  DISPATCHED: '已派单待接单',
  ACCEPTED: '已接单待服务',
  IN_SERVICE: '服务执行中',
  PENDING_CONFIRM: '待用户确认',
  COMPLETED: '已完成待评价',
  EVALUATED: '已评价',
  CANCELLED: '已取消',
};

export const ServiceCategoryLabelMap: Record<string, string> = {
  MEAL: '助餐服务',
  CLEANING: '居家保洁',
  BATH: '上门助浴',
  ESCORT: '就医陪诊',
  REHAB: '康复陪伴',
  COMPANION: '关怀陪伴',
};

export const CareLevelLabelMap: Record<string, string> = {
  SELF_CARE: '自理',
  MILD: '轻度照护',
  MODERATE: '中度照护',
  SEVERE: '重度照护',
};

export const LivingStatusLabelMap: Record<string, string> = {
  ALONE: '独居',
  COUPLE: '老两口',
  WITH_FAMILY: '与子女同住',
};

export const StaffServiceStatusLabelMap: Record<string, string> = {
  ACTIVE: '在岗',
  LEAVE: '休假',
  INACTIVE: '离岗',
};

export const CertLevelLabelMap: Record<string, string> = {
  JUNIOR: '初级',
  STANDARD: '标准',
  SENIOR: '高级',
  EXPERT: '资深专家',
};

export const ShiftSlotLabelMap: Record<string, string> = {
  MORNING: '上午班 (08:00-12:00)',
  AFTERNOON: '下午班 (13:30-17:30)',
  EVENING: '晚间班 (18:00-21:00)',
};

export const ScheduleStatusLabelMap: Record<string, string> = {
  AVAILABLE: '可预约',
  FULL: '已约满',
  OFF: '停班',
};

export const DispatchStatusLabelMap: Record<string, string> = {
  PENDING_ACCEPT: '待接单',
  ACCEPTED: '已接单',
  REJECTED: '已拒单',
  REASSIGNED: '已改派',
  CANCELLED: '已取消',
};

export const ExecStatusLabelMap: Record<string, string> = {
  IN_PROGRESS: '服务执行中',
  SUBMITTED: '已完工待确认',
  CONFIRMED: '用户已确认',
};

export const FamilyRelationTypeLabelMap: Record<string, string> = {
  SON: '儿子',
  DAUGHTER: '女儿',
  SPOUSE: '配偶',
  OTHER: '其他亲属',
};

export const BindStatusLabelMap: Record<string, string> = {
  PENDING: '待审核',
  APPROVED: '已通过',
  REJECTED: '已驳回',
};

/** 社区养老需求辅助评估建议分级（仅作社区服务安排参考，非医学诊断） */
export const AssessmentLevelLabelMap: Record<string, string> = {
  LEVEL_1_LIGHT: '一级（轻度基础服务）',
  LEVEL_2_MEDIUM: '二级（中度照护服务）',
  LEVEL_3_INTENSIVE: '三级（重点密集照护）',
};

/** 紧急求助事件类型 */
export const EmergencyTypeLabelMap: Record<string, string> = {
  FALL: '跌倒求助',
  DISCOMFORT: '身体不适',
  DEVICE_ALERT: '居家设备告警',
  OTHER: '其他紧急求助',
};

/** 紧急事件严重程度 */
export const EmergencySeverityLabelMap: Record<string, string> = {
  HIGH: '高危紧急',
  MEDIUM: '中度紧急',
  LOW: '一般求助',
};

/** 紧急事件处置状态（展示映射，含历史数据兼容） */
export const EmergencyStatusLabelMap: Record<string, string> = {
  REPORTED: '待受理',
  DISPATCHED: '已分派',
  PROCESSING: '处置中',
  RESOLVED: '已结案',
  FALSE_ALARM: '误报',
};

/** 紧急事件筛选状态（与后端 VALID_EVENT_STATUSES 保持严格一致） */
export const EmergencyFilterStatusLabelMap: Record<string, string> = {
  REPORTED: '待受理',
  PROCESSING: '处置中',
  RESOLVED: '已结案',
  FALSE_ALARM: '误报',
};

/** 站内通知消息类型 */
export const NotifyTypeLabelMap: Record<string, string> = {
  ORDER: '订单通知',
  DISPATCH: '派单提醒',
  EMERGENCY: '应急预警',
  SYSTEM: '系统通知',
};

/** 通用语义色阶 */
export type ToneType = 'primary' | 'success' | 'warning' | 'danger' | 'info';

/** 订单状态语义色映射 */
export const OrderStatusToneMap: Record<string, ToneType> = {
  PAUSED: 'info',
  PENDING_REVIEW: 'warning',
  REVIEW_REJECTED: 'danger',
  PENDING_DISPATCH: 'warning',
  DISPATCHED: 'primary',
  ACCEPTED: 'primary',
  IN_SERVICE: 'primary',
  PENDING_CONFIRM: 'warning',
  COMPLETED: 'success',
  EVALUATED: 'success',
  CANCELLED: 'danger',
};

/** 老人照护等级语义色映射 */
export const CareLevelToneMap: Record<string, ToneType> = {
  SELF_CARE: 'success',
  MILD: 'info',
  MODERATE: 'warning',
  SEVERE: 'danger',
};

/** 紧急事件严重程度语义色映射 */
export const EmergencySeverityToneMap: Record<string, ToneType> = {
  HIGH: 'danger',
  MEDIUM: 'warning',
  LOW: 'info',
};

/** 紧急事件处置状态语义色映射 */
export const EmergencyStatusToneMap: Record<string, ToneType> = {
  REPORTED: 'danger',
  DISPATCHED: 'warning',
  PROCESSING: 'primary',
  RESOLVED: 'success',
  FALSE_ALARM: 'info',
};

/** 家属绑定审核状态语义色映射 */
export const BindStatusToneMap: Record<string, ToneType> = {
  PENDING: 'warning',
  APPROVED: 'success',
  REJECTED: 'danger',
};

/** 服务人员在岗状态语义色映射 */
export const StaffServiceStatusToneMap: Record<string, ToneType> = {
  ACTIVE: 'success',
  LEAVE: 'warning',
  INACTIVE: 'info',
};

/** 排班状态语义色映射 */
export const ScheduleStatusToneMap: Record<string, ToneType> = {
  AVAILABLE: 'success',
  FULL: 'warning',
  OFF: 'info',
};

/** 站内通知类型语义色映射 */
export const NotifyTypeToneMap: Record<string, ToneType> = {
  EMERGENCY: 'danger',
  DISPATCH: 'warning',
  ORDER: 'primary',
  SYSTEM: 'info',
};
