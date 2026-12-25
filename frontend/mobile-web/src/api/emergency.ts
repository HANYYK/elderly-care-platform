import type { EmergencyEventVO, EmergencyReportRequest } from '@shared/index';
import { http } from './http';

/** 上报紧急求助事件 */
export function reportEmergencyApi(data: EmergencyReportRequest) {
  return http.post<EmergencyEventVO>('/emergencies', data);
}

export function myEmergencies(elderId:number) {
  return http.get<EmergencyEventVO[]>('/emergencies/mine', { params:{elderId} });
}
