import type {
  CheckInRequest,
  ConfirmOrderRequest,
  DepartRequest,
  DepartResultVO,
  DispatchRejectRequest,
  ElderProfileVO,
  EvaluationCreateRequest,
  EvaluationVO,
  ExecutionRecordVO,
  OrderCancelRequest,
  OrderCreateRequest,
  OrderDetailVO,
  OrderQueryParams,
  OrderVO,
  PageResult,
  SubmitExecutionRequest,
} from '@shared/index';
import { http, type MobileRequestConfig } from './http';

export function listBookableEldersApi() {
  return http.get<PageResult<ElderProfileVO>>('/elders', {
    params: { pageNum: 1, pageSize: 50, status: 1 },
  });
}

export function createOrderApi(data: OrderCreateRequest, config?: MobileRequestConfig) {
  return http.post<number>('/orders', data, config);
}

export function pageOrdersApi(params: OrderQueryParams) {
  return http.get<PageResult<OrderVO>>('/orders', { params });
}

export function getOrderDetailApi(id: number) {
  return http.get<OrderDetailVO>(`/orders/${id}`);
}

export function cancelOrderApi(id: number, data: OrderCancelRequest) {
  return http.post<void>(`/orders/${id}/cancel`, data);
}

export function confirmOrderApi(id: number, data?: ConfirmOrderRequest) {
  return http.post<void>(`/orders/${id}/confirm`, data ?? {});
}

export function submitEvaluationApi(id: number, data: EvaluationCreateRequest) {
  return http.post<EvaluationVO>(`/orders/${id}/evaluation`, data);
}

export function getOrderEvaluationApi(id: number) {
  return http.get<EvaluationVO | null>(`/orders/${id}/evaluation`);
}

export function acceptDispatchApi(id: number) {
  return http.post<void>(`/orders/${id}/dispatch/accept`);
}

export function rejectDispatchApi(id: number, data: DispatchRejectRequest) {
  return http.post<void>(`/orders/${id}/dispatch/reject`, data);
}

export function departOrderApi(id: number, data?: DepartRequest) {
  return http.post<DepartResultVO>(`/orders/${id}/depart`, data ?? {});
}

export function checkInOrderApi(id: number, data: CheckInRequest) {
  return http.post<ExecutionRecordVO>(`/orders/${id}/execution/check-in`, data);
}

export function submitOrderExecutionApi(id: number, data: SubmitExecutionRequest) {
  return http.post<ExecutionRecordVO>(`/orders/${id}/execution/submit`, data);
}

export function getOrderExecutionApi(id: number) {
  return http.get<ExecutionRecordVO | null>(`/orders/${id}/execution`);
}
