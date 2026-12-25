/** 社区养老服务项目展示对象 */
export interface ServiceItemVO {
  id: number;
  communityId: number | null;
  communityName?: string;
  itemCode: string;
  itemName: string;
  category: string;
  minimumLevel?: string;
  requiredSkillCode: string | null;
  skillName?: string | null;
  durationMinutes: number;
  price: number;
  subsidyEligible: number;
  description: string | null;
  status: number;
  createTime: string;
  updateTime?: string;
}

/** 服务分类统计项 */
export interface ServiceCategorySummary {
  category: string;
  label: string;
  count: number;
}

/** 服务技能下拉选项 */
export interface SkillOptionVO {
  skillCode: string;
  skillName: string;
}

/** 服务项目分页查询参数 */
export interface ServiceItemQueryParams {
  pageNum: number;
  pageSize: number;
  keyword?: string;
  category?: string;
  status?: number;
  communityId?: number;
}

/** 新增服务项目请求体 */
export interface ServiceItemCreateRequest {
  itemCode?: string;
  communityId: number | null;
  itemName: string;
  category: string;
  minimumLevel?: string;
  requiredSkillCode?: string | null;
  durationMinutes: number;
  price: number;
  subsidyEligible: number;
  description?: string;
  status: number;
}

/** 修改服务项目请求体 */
export type ServiceItemUpdateRequest = Omit<ServiceItemCreateRequest, 'itemCode'>;

/** 上下架响应 */
export interface ServiceItemStatusResponse {
  id: number;
  status: number;
  warning: string | null;
}
