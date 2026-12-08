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
  userType: string;
  roles: string[];
  permissions: string[];
}

/** 登录成功响应 */
export interface LoginResponse {
  token: string;
  tokenType: string;
  expiresIn: number;
  user: UserProfile;
}
