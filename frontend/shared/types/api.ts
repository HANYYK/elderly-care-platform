/** 后端统一响应包装结构 */
export interface Result<T> {
  code: number;
  message: string;
  data: T;
  timestamp: number;
}

/** 统一分页结果封装 */
export interface PageResult<T> {
  total: number;
  pageNum: number;
  pageSize: number;
  records: T[];
}

/** 服务探活响应 */
export interface HealthStatus {
  status: string;
  application: string;
  database: string;
  communityCount: number;
  timestamp: string;
}
