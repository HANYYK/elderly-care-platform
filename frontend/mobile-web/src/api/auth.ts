import type { LoginRequest, LoginResponse, UserProfile } from '@shared/index';
import { http } from './http';

export function loginApi(data: LoginRequest) {
  return http.post<LoginResponse>('/auth/login', data);
}

export function logoutApi() {
  return http.post<void>('/auth/logout');
}

export function getMeApi() {
  return http.get<UserProfile>('/auth/me');
}
