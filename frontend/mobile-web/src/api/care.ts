import type { AssessmentVO, OrderCreateRequest } from '@shared/index';
import { http } from './http';

export interface CareEvent {
  orderId: number;
  itemName: string;
  kind: string;
  occurredAt: string;
}

export const timelineApi = (elderId: number, page: number) =>
  http.get<CareEvent[]>(`/orders/timeline/${elderId}`, { params: { page } });

export const latestNeedsApi = (elderId: number) =>
  http.get<AssessmentVO | null>(`/elders/${elderId}/assessments/latest`);

export const createPlanApi = (booking: OrderCreateRequest, dates: string[]) =>
  http.post<number>('/orders/plans', { booking, dates });

export const changePlanApi = (id: number, action: string) =>
  http.post<number>(`/orders/${id}/plan/${action}`, {});
