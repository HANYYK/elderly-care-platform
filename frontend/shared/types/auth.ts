/** 登录请求体 */
export interface LoginRequest {
  username: string;
  password: string;
}

/** 当前登录用户信息与权限集合 */
export interface UserProfile {
  id: number;
  username: string;
  realName: string;
  phone: string | null;
  communityId: number | null;
  communityName: string;
  boundCommunityIds?: number[];
  userType: string;
  lastLoginTime?: string | null;
  roles: string[];
  permissions: string[];
}

/** 修改当前用户登录密码请求体 */
export interface ChangePasswordRequest {
  oldPassword: string;
  newPassword: string;
  confirmPassword: string;
}

/** 修改当前用户个人资料请求体 */
export interface UpdateProfileRequest {
  realName: string;
  phone: string;
}

/** 登录成功响应 */
export interface LoginResponse {
  token: string;
  tokenType: string;
  expiresIn: number;
  user: UserProfile;
}

/** 算术人机验证码 */
export interface CaptchaResponse {
  captchaId: string;
  question: string;
}

/** 区域管理员自助注册请求 */
export interface RegisterAreaAdminRequest {
  username: string;
  password: string;
  realName: string;
  phone?: string;
  communityName: string;
  captchaId: string;
  captchaAnswer: string;
}

/** 区域管理员自助注册响应 */
export interface RegisterAreaAdminResponse {
  userId: number;
  communityId: number;
}

/** 公开社区服务台联系方式（未登录帮助弹窗用） */
export interface PublicCommunityContactVO {
  id: number;
  communityName: string;
  contactName: string;
  contactPhone: string;
}
