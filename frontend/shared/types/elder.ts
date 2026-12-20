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
export type ElderProfileUpdateRequest = Omit<ElderProfileCreateRequest, 'elderCode'> & {
  clearUserId?: boolean;
};

/** 老人与家属绑定关系展示对象 */
export interface FamilyRelationVO {
  id: number;
  elderId: number;
  elderCode: string;
  elderName: string;
  elderPhone: string | null;
  elderAddress: string;
  communityId: number | null;
  communityName: string;
  familyUserId: number;
  familyName: string;
  familyPhone: string | null;
  relationType: string;
  isPrimary: number;
  bindStatus: 'PENDING' | 'APPROVED' | 'REJECTED' | string;
  reviewerId: number | null;
  reviewerName: string | null;
  reviewRemark: string | null;
  createTime: string;
  updateTime: string;
}

/** 家属提交绑定申请请求体 */
export interface FamilyBindRequest {
  elderCode: string;
  relationType: string;
  isPrimary?: number;
}

/** 社区审核家属绑定请求体 */
export interface FamilyBindReviewRequest {
  pass: boolean;
  reviewRemark?: string;
}

/** 管理端家属绑定分页查询参数 */
export interface FamilyBindQueryParams {
  pageNum: number;
  pageSize: number;
  bindStatus?: string;
  keyword?: string;
  communityId?: number;
}

/** 提交社区养老需求辅助评估请求体（非医学诊断） */
export interface AssessmentSubmitRequest {
  adlScore: number;
  livingRiskScore: number;
  socialSupportScore: number;
  assessmentNote?: string;
}

/** 社区养老需求辅助评估展示对象（非医学诊断） */
export interface AssessmentVO {
  id: number;
  elderId: number;
  elderCode: string;
  elderName: string;
  livingStatus: string;
  communityId: number | null;
  communityName: string;
  assessorUserId: number;
  assessorName: string;
  adlScore: number;
  livingRiskScore: number;
  socialSupportScore: number;
  compositeScore: number;
  suggestedLevel: 'LEVEL_1_LIGHT' | 'LEVEL_2_MEDIUM' | 'LEVEL_3_INTENSIVE' | string;
  recommendedServices: string;
  recommendedServiceList: string[];
  assessmentNote: string | null;
  assessedAt: string;
  disclaimer: string;
  createTime: string;
}
