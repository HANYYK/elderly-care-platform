/** 社区养老服务项目展示对象 */
export interface ServiceItemVO {
  id: number;
  communityId: number | null;
  itemCode: string;
  itemName: string;
  category: string;
  requiredSkillCode: string | null;
  durationMinutes: number;
  price: number;
  subsidyEligible: number;
  description: string | null;
  status: number;
  createTime: string;
}

/** 服务分类统计项 */
export interface ServiceCategorySummary {
  category: string;
  label: string;
  count: number;
}
