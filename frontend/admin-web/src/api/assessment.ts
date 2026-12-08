import type { AssessmentSubmitRequest, AssessmentVO } from '@shared/index';
import { http } from './http';

/** 提交老人社区养老需求辅助评估（非医学诊断） */
export function submitAssessmentApi(elderId: number, data: AssessmentSubmitRequest) {
  return http.post<AssessmentVO>(`/elders/${elderId}/assessments`, data);
}

/** 查询老人历史需求辅助评估记录（按评估时间倒序） */
export function listAssessmentsApi(elderId: number) {
  return http.get<AssessmentVO[]>(`/elders/${elderId}/assessments`);
}

/** 查询老人最近一次需求辅助评估 */
export function getLatestAssessmentApi(elderId: number) {
  return http.get<AssessmentVO | null>(`/elders/${elderId}/assessments/latest`);
}
