import type { ShiftSlot } from './schedule';

export interface OrderVO {
  categorySnapshot?: string; durationSnapshot?: number;
  planId?: string | null;
  followStatus?: string | null;
  followStartedAt?: string | null;
  followClosedAt?: string | null;
  followResult?: string | null;
  followStartedBy?: number | null;
  followClosedBy?: number | null;
  id: number;
  orderNo: string;
  communityId: number;
  communityName: string;
  elderId: number;
  elderName: string;
  elderPhone: string;
  requesterUserId: number;
  requesterName: string;
  serviceItemId: number;
  serviceItemName: string;
  serviceItemCategory: string;
  serviceItemPrice: number;
  appointmentDate: string;
  appointmentSlot: ShiftSlot;
  serviceAddress: string;
  contactPhone: string;
  remark: string | null;
  totalAmount: number;
  orderStatus: string;
  createTime?: string;
  updateTime?: string;
}

export interface OrderDispatchVO {
  id: number;
  orderId: number;
  staffId: number;
  staffName: string;
  scheduleId: number | null;
  dispatcherUserId: number;
  dispatcherName: string;
  recommendScore: number | null;
  dispatchStatus: string;
  dispatchedAt: string;
  respondedAt: string | null;
  rejectReason: string | null;
}

export interface OrderDetailVO extends OrderVO {
  serviceDetails?: string;
  elderAddress: string;
  reviewerId: number | null;
  reviewerName: string | null;
  reviewedAt: string | null;
  reviewRemark: string | null;
  cancelReason: string | null;
  departTime?: string | null;
  checkInTime?: string | null;
  travelMinutes?: number | null;
  version: number;
  dispatches: OrderDispatchVO[];
}

export interface ReviewRequest {
  reviewPass: boolean;
  reviewRemark?: string;
}

export interface DispatchRequest {
  staffId: number;
  scheduleId?: number;
}

export interface DispatchRejectRequest {
  rejectReason: string;
}

export interface RecommendStaffVO {
  remainingMinutes: number;
  familiarServiceCount: number;
  scoreBreakdown: Record<string,number>;
  staffId: number;
  staffCode: string;
  staffName: string;
  jobTitle: string;
  communityId: number;
  communityName: string;
  avgRating: number;
  scheduleId: number;
  remainingQuota: number;
  todayOrderCount: number;
  recommendScore: number;
  matchReasons: string[];
}

export interface DispatchResultVO {
  dispatchId: number;
  orderId: number;
  staffId: number;
  staffName: string;
  scheduleId: number;
  recommendScore: number;
  dispatchStatus: string;
  warning: string | null;
}

export interface ExecutionRecordVO {
  taskResults?: string;
  id: number;
  orderId: number;
  staffId: number;
  staffName: string;
  checkInTime: string | null;
  arrivalConfirmed?: boolean | null;
  checkOutTime: string | null;
  serviceMinutes: number | null;
  serviceSummary: string | null;
  abnormalNote: string | null;
  careAdvice?: string | null;
  execStatus: string;
  confirmedByUserId: number | null;
  confirmedByName: string | null;
  confirmedAt: string | null;
  checkInPhotoUrl?: string | null;
  checkInPhotoKey?: string | null;
  checkInLng?: number | null;
  checkInLat?: number | null;
  createTime?: string;
  updateTime?: string;
}

export interface FileUploadVO {
  fileKey: string;
}

export interface CheckInRequest {
  arrivalConfirmed?: boolean;
  checkInPhotoKey: string;
  lng?: number;
  lat?: number;
  remark?: string;
}

export interface DepartRequest {
  lng?: number;
  lat?: number;
}

export interface DepartResultVO {
  orderId: number;
  departTime: string;
  departLng: number | null;
  departLat: number | null;
}

export interface SubmitExecutionRequest {
  completedTasks?: string[];
  serviceSummary: string;
  abnormalNote?: string;
  careAdvice?: string;
}

export interface ConfirmOrderRequest {
  remark?: string;
}

export interface EvaluationCreateRequest {
  overallScore: number;
  punctualityScore: number;
  attitudeScore: number;
  commentText?: string;
}

export interface EvaluationVO {
  id: number;
  orderId: number;
  elderId: number;
  elderName: string;
  staffId: number;
  staffName: string;
  evaluatorUserId: number;
  evaluatorName: string;
  overallScore: number;
  punctualityScore: number;
  attitudeScore: number;
  commentText: string | null;
  createTime: string;
}

export interface OrderCreateRequest {
  requestId?: string; confirmSlotConflict?: boolean; serviceDetails?: Record<string,string>;
  elderId: number;
  serviceItemId: number;
  appointmentDate: string;
  appointmentSlot: ShiftSlot;
  serviceAddress: string;
  contactPhone: string;
  remark?: string;
}

export interface OrderQueryParams {
  followStatus?: string;
  planId?: string;
  elderId?: number;
  statuses?: string;
  pageNum?: number;
  pageSize?: number;
  orderStatus?: string;
  keyword?: string;
  dateFrom?: string;
  dateTo?: string;
  communityId?: number;
  assignedToMe?: boolean;
}

export interface OrderCancelRequest {
  cancelReason: string;
}
