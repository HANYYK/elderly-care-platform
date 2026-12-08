import type { ShiftSlot } from './schedule';

export interface OrderVO {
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

export interface OrderDetailVO extends OrderVO {
  elderAddress: string;
  reviewerId: number | null;
  reviewerName: string | null;
  reviewedAt: string | null;
  reviewRemark: string | null;
  cancelReason: string | null;
  version: number;
}

export interface OrderCreateRequest {
  elderId: number;
  serviceItemId: number;
  appointmentDate: string;
  appointmentSlot: ShiftSlot;
  serviceAddress: string;
  contactPhone: string;
  remark?: string;
}

export interface OrderQueryParams {
  pageNum?: number;
  pageSize?: number;
  orderStatus?: string;
  keyword?: string;
  dateFrom?: string;
  dateTo?: string;
  communityId?: number;
}

export interface OrderCancelRequest {
  cancelReason: string;
}
