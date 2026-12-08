import type {
  CommunityInfo,
  HealthStatus,
  ServiceCategorySummary,
  ServiceItemVO,
} from '@shared/index';
import { http } from './http';

export function getHealthApi() {
  return http.get<HealthStatus>('/health');
}

export function listCommunitiesApi() {
  return http.get<CommunityInfo[]>('/system/communities');
}

export function listServiceCategoriesApi() {
  return http.get<ServiceCategorySummary[]>('/service-items/categories');
}

export function listServiceItemsApi(params?: { category?: string; keyword?: string }) {
  return http.get<ServiceItemVO[]>('/service-items', { params });
}
