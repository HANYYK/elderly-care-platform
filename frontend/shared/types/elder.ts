/** 老人档案展示对象 */
export interface ElderProfileVO {
  id: number;
  userId: number | null;
  communityId: number;
  communityName: string;
  elderCode: string;
  name: string;
  gender: number;
  birthDate: string | null;
  idCardMasked: string | null;
  phone: string | null;
  address: string;
  livingStatus: string;
  careLevel: string;
  healthTags: string | null;
  emergencyContactName: string | null;
  emergencyContactPhone: string | null;
  status: number;
  createTime: string;
  updateTime: string;
}

/** 老人档案分页查询参数 */
export interface ElderProfileQueryParams {
  pageNum: number;
  pageSize: number;
  keyword?: string;
  careLevel?: string;
  livingStatus?: string;
  status?: number;
  communityId?: number;
}

/** 新增老人档案请求体 */
export interface ElderProfileCreateRequest {
  elderCode?: string;
  userId?: number | null;
  communityId?: number | null;
  name: string;
  gender: number;
  birthDate?: string | null;
  idCardMasked?: string;
  phone?: string;
  address: string;
  livingStatus: string;
  careLevel: string;
  healthTags?: string;
  emergencyContactName?: string;
  emergencyContactPhone?: string;
  status?: number;
}

/** 修改老人档案请求体 */
export type ElderProfileUpdateRequest = Omit<ElderProfileCreateRequest, 'elderCode'>;
