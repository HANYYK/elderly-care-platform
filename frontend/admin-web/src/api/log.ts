import type { OperationLogQueryParams, OperationLogVO, PageResult } from '@shared/index';
import { http } from './http';

/** 分页查询系统操作审计日志（只读） */
export function pageOperationLogsApi(params: OperationLogQueryParams) {
  return http.get<PageResult<OperationLogVO>>('/system/logs', { params });
}
