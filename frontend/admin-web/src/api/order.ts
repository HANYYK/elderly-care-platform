import type {
  ConfirmOrderRequest,
  DispatchRequest,
  DispatchResultVO,
  EvaluationVO,
  ExecutionRecordVO,
  OrderCancelRequest,
  OrderDetailVO,
  OrderQueryParams,
  OrderVO,
  PageResult,
  RecommendStaffVO,
  ReviewRequest,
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

export function cancelOrderApi(id: number, data: OrderCancelRequest) {
  return http.post<void>(`/orders/${id}/cancel`, data);
}

export function reassignDispatchApi(id: number, data?: { reason?: string }) {
  return http.post<void>(`/orders/${id}/dispatch/reassign`, data ?? {});
}

export function getOrderExecutionApi(orderId: number) {
  return http.get<ExecutionRecordVO | null>(`/orders/${orderId}/execution`);
}

export function confirmOrderApi(id: number, data?: ConfirmOrderRequest) {
  return http.post<void>(`/orders/${id}/confirm`, data ?? {});
}

export function getOrderEvaluationApi(id: number) {
  return http.get<EvaluationVO | null>(`/orders/${id}/evaluation`);
}

export function exportOrdersCsvApi(purpose:string, params: Omit<OrderQueryParams, 'pageNum' | 'pageSize'>) {
  return http.getBlob('/orders/export', { params, headers:{'X-Export-Purpose':purpose} });
}
