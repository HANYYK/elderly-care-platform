import type {
  CaptchaResponse,
  ChangePasswordRequest,
  LoginRequest,
  LoginResponse,
  RegisterAreaAdminRequest,
  RegisterAreaAdminResponse,
  UpdateProfileRequest,
  UserProfile,
} from '@shared/index';
import { http } from './http';

export function getCaptchaApi() {
  return http.get<CaptchaResponse>('/auth/captcha');
}

export function registerAreaAdminApi(data: RegisterAreaAdminRequest) {
  return http.post<RegisterAreaAdminResponse>('/auth/register-area-admin', data);
}

export function loginApi(data: LoginRequest) {
  return http.post<LoginResponse>('/auth/login', data);
}

export function logoutApi(overrideToken?: string) {
  return http.post<void>(
    '/auth/logout',
    undefined,
    overrideToken
      ? {
          headers: {
            Authorization: `Bearer ${overrideToken}`,
          },
        }
      : undefined,
  );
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
