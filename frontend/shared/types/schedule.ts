export type ShiftSlot = 'MORNING' | 'AFTERNOON' | 'EVENING';
export type ScheduleStatus = 'AVAILABLE' | 'FULL' | 'OFF';

export interface StaffScheduleVO {
  id: number;
  staffId: number;
  staffCode: string;
  staffName: string;
  jobTitle: string;
  communityId: number;
  communityName: string;
  workDate: string;
  shiftSlot: ShiftSlot;
  maxOrders: number;
  bookedOrders: number;
  scheduleStatus: ScheduleStatus;
  version: number;
  createTime?: string;
  updateTime?: string;
}

export interface StaffScheduleQueryParams {
  pageNum?: number;
  pageSize?: number;
  staffId?: number;
  workDateFrom?: string;
  workDateTo?: string;
  shiftSlot?: string;
  scheduleStatus?: string;
  communityId?: number;
}

export interface StaffScheduleCreateRequest {
  staffId: number;
  workDate: string;
  shiftSlot: ShiftSlot;
  maxOrders?: number;
}

export interface StaffScheduleUpdateRequest {
  maxOrders: number;
  scheduleStatus: ScheduleStatus;
}

export interface StaffScheduleBatchRequest {
  staffIds: number[];
  dateFrom: string;
  dateTo: string;
  shiftSlots: ShiftSlot[];
  maxOrders?: number;
}

export interface StaffScheduleBatchResponse {
  totalRequested: number;
  createdCount: number;
  skippedCount: number;
}
