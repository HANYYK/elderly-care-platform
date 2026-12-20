export interface StaffSkillVO {
  skillId: number;
  skillCode: string;
  skillName: string;
  certLevel: string;
}

export interface StaffVO {
  id: number;
  userId: number | null;
  communityId: number;
  communityName: string;
  staffCode: string;
  staffName: string;
  phone: string;
  gender: number;
  jobTitle: string;
  workYears: number;
  avgRating: number;
  serviceStatus: string;
  skills: StaffSkillVO[];
  createTime?: string;
  updateTime?: string;
}

export interface StaffQueryParams {
  pageNum?: number;
  pageSize?: number;
  keyword?: string;
  serviceStatus?: string;
  skillCode?: string;
  communityId?: number;
}

export interface StaffCreateRequest {
  userId?: number | null;
  communityId?: number | null;
  staffName: string;
  phone: string;
  gender?: number;
  jobTitle?: string;
  workYears?: number;
  serviceStatus?: string;
}

export interface StaffUpdateRequest {
  userId?: number | null;
  clearUserId?: boolean;
  communityId?: number | null;
  staffName: string;
  phone: string;
  gender?: number;
  jobTitle?: string;
  workYears?: number;
  serviceStatus?: string;
}

export interface StaffSkillItemRequest {
  skillId: number;
  certLevel?: string;
}

export interface StaffSkillReplaceRequest {
  skills: StaffSkillItemRequest[];
}

export interface ServiceSkillVO {
  id: number;
  skillCode: string;
  skillName: string;
  description: string | null;
  status: number;
  createTime?: string;
  updateTime?: string;
}

export interface ServiceSkillCreateRequest {
  skillCode: string;
  skillName: string;
  description?: string;
  status?: number;
}

export interface ServiceSkillUpdateRequest {
  skillCode?: string;
  skillName: string;
  description?: string;
  status: number;
}
