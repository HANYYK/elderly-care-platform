import type {
  OrderDetailVO,
  OrderQueryParams,
  OrderVO,
  PageResult,
} from '@shared/index';
import { http } from './http';

export function pageOrdersApi(params: OrderQueryParams) {
  return http.get<PageResult<OrderVO>>('/orders', { params });
}

export function getOrderDetailApi(id: number) {
  return http.get<OrderDetailVO>(`/orders/${id}`);
}
