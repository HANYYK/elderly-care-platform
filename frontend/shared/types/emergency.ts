/** 紧急事件上报请求体 */
export interface EmergencyReportRequest {
  requestId?: string;
  elderId: number;
  eventType: 'FALL' | 'DISCOMFORT' | 'DEVICE_ALERT' | 'OTHER' | string;
  severityLevel?: 'LOW' | 'MEDIUM' | 'HIGH' | string;
  locationText: string;
  description: string;
}

/** 管理端紧急事件分页查询参数 */
export interface EmergencyQueryParams {
  pageNum: number;
  pageSize: number;
  eventStatus?: string;
  severityLevel?: string;
  dateFrom?: string;
  dateTo?: string;
  communityId?: number;
}

/** 紧急事件结案请求体 */
export interface EmergencyResolveRequest {
  resultStatus: 'RESOLVED' | 'FALSE_ALARM';
  handleResult: string;
}

/** 紧急事件展示对象 */
export interface EmergencyEventVO {
  communityNotified?: number | null;
  areaNotified?: number | null;
  escalatedAt?: string | null;
  responseDueAt?: string | null;
  remindedAt?: string | null;
  id: number;
  eventNo: string;
  communityId: number;
  communityName: string;
  elderId: number;
  elderCode: string;
  elderName: string;
  elderPhone: string | null;
  reporterUserId: number;
  reporterName: string;
  reporterPhone: string | null;
  eventType: string;
  eventTypeLabel: string;
  severityLevel: 'LOW' | 'MEDIUM' | 'HIGH' | string;
  locationText: string;
  description: string;
  eventStatus: 'REPORTED' | 'DISPATCHED' | 'PROCESSING' | 'RESOLVED' | 'FALSE_ALARM' | string;
  handlerUserId: number | null;
  handlerName: string | null;
  handledAt: string | null;
  handleResult: string | null;
  resolvedAt: string | null;
  createTime: string;
  updateTime: string;
}
