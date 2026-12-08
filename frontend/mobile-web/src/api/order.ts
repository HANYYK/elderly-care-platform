import type {
  ElderProfileVO,
  OrderCancelRequest,
  OrderCreateRequest,
  OrderDetailVO,
  OrderQueryParams,
  OrderVO,
  PageResult,
} from '@shared/index';
import { http } from './http';

export function listBookableEldersApi() {
  return http.get<PageResult<ElderProfileVO>>('/elders', {
    params: { pageNum: 1, pageSize: 50, status: 1 },
  });
}

export function createOrderApi(data: OrderCreateRequest) {
  return http.post<number>('/orders', data);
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
