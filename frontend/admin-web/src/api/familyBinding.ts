import type {
  FamilyBindQueryParams,
  FamilyBindReviewRequest,
  FamilyRelationVO,
  PageResult,
} from '@shared/index';
import { http } from './http';

export function pageFamilyBindingsApi(params: FamilyBindQueryParams) {
  return http.get<PageResult<FamilyRelationVO>>('/family-bindings', { params });
}

export function reviewFamilyBindingApi(id: number, data: FamilyBindReviewRequest) {
  return http.put<void>(`/family-bindings/${id}/review`, data);
}

export function unbindFamilyBindingApi(id: number) {
  return http.delete<void>(`/family-bindings/${id}`);
}
