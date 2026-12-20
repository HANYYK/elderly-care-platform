import type {
  ChangePasswordRequest,
  LoginRequest,
  LoginResponse,
  PublicCommunityContactVO,
  UpdateProfileRequest,
  UserProfile,
} from '@shared/index';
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

export function changePasswordApi(data: ChangePasswordRequest) {
  return http.post<void>('/auth/password', data);
}

export function updateProfileApi(data: UpdateProfileRequest) {
  return http.put<UserProfile>('/auth/profile', data);
}

export function getPublicCommunityContactsApi() {
  return http.get<PublicCommunityContactVO[]>('/auth/community-contacts');
}
