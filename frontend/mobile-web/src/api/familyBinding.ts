import type { FamilyBindRequest, FamilyRelationVO } from '@shared/index';
import { http } from './http';

export function applyFamilyBindingApi(data: FamilyBindRequest) {
  return http.post<number>('/family-bindings', data);
}

export function listMyFamilyBindingsApi() {
  return http.get<FamilyRelationVO[]>('/family-bindings/mine');
}

export function unbindFamilyBindingApi(id: number) {
  return http.delete<void>(`/family-bindings/${id}`);
}
