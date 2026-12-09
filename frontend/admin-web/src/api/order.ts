import type {
  ConfirmOrderRequest,
  DispatchRejectRequest,
  DispatchRequest,
  DispatchResultVO,
  EvaluationVO,
  ExecutionRecordVO,
  OrderDetailVO,
  OrderQueryParams,
  OrderVO,
  PageResult,
  RecommendStaffVO,
  ReviewRequest,
  SubmitExecutionRequest,
} from '@shared/index';
import { http } from './http';

export function pageOrdersApi(params: OrderQueryParams) {
  return http.get<PageResult<OrderVO>>('/orders', { params });
}

export function getOrderDetailApi(id: number) {
  return http.get<OrderDetailVO>(`/orders/${id}`);
}

export function reviewOrderApi(id: number, data: ReviewRequest) {
  return http.put<void>(`/orders/${id}/review`, data);
}

export function recommendStaffApi(id: number) {
  return http.get<RecommendStaffVO[]>(`/orders/${id}/recommend-staff`);
}

export function dispatchOrderApi(id: number, data: DispatchRequest) {
  return http.post<DispatchResultVO>(`/orders/${id}/dispatch`, data);
}

export function acceptDispatchApi(id: number) {
  return http.post<void>(`/orders/${id}/dispatch/accept`);
}

export function rejectDispatchApi(id: number, data: DispatchRejectRequest) {
  return http.post<void>(`/orders/${id}/dispatch/reject`, data);
}

export function getOrderExecutionApi(orderId: number) {
  return http.get<ExecutionRecordVO | null>(`/orders/${orderId}/execution`);
}

export function checkInOrderApi(orderId: number, remark?: string) {
  return http.post<ExecutionRecordVO>(`/orders/${orderId}/execution/check-in`, remark ? { remark } : {});
}

export function submitOrderExecutionApi(orderId: number, data: SubmitExecutionRequest) {
  return http.post<ExecutionRecordVO>(`/orders/${orderId}/execution/submit`, data);
}

export function confirmOrderApi(id: number, data?: ConfirmOrderRequest) {
  return http.post<void>(`/orders/${id}/confirm`, data ?? {});
}

export function getOrderEvaluationApi(id: number) {
  return http.get<EvaluationVO | null>(`/orders/${id}/evaluation`);
}

export function exportOrdersCsvApi(params: Omit<OrderQueryParams, 'pageNum' | 'pageSize'>) {
  return http.getBlob('/orders/export', { params });
}
