type Field = [string,string,string[]?]
interface ServiceForm { fields: Field[]; tasks: string[] }
export const forms: Record<string, ServiceForm> = {
  CLEANING: {
    fields: [['areas','清洁区域（可填写多个）'],['supplies','清洁用品',['家中提供','需要携带']]],
    tasks: ['地面清洁','家具擦拭','厨房清洁','卫生间清洁','物品整理','垃圾清理'],
  },
  BATH: {
    fields: [['mobility','行动能力',['独立行走','需要协助','使用辅助器具']],['present','家属在场',['是','否','待确认']],
      ['contact','紧急联系人及电话'],['facilities','洗浴设施（选填）'],['preference','人员偏好（选填）',['不限','男','女']]],
    tasks: ['洗浴协助','洗头协助','更衣协助'],
  },
  ESCORT: {
    fields: [['hospital','就诊医院'],['department','科室（选填）'],['time','预计就诊时间'],['meeting','集合地点'],['contact','家属联系电话']],
    tasks: ['陪同挂号','陪同候诊','陪同检查','协助取药','办理手续','陪同返回'],
  },
  MEAL: {
    fields: [['period','配送餐次',['午餐']],['receiver','接收方式',['本人接收','家属代收']],['diet','饮食偏好、忌口或过敏信息（选填）']],
    tasks: ['确认取餐','配送到达','确认接收'],
  },
}
export function submissionId() {
  let body = '', id = ''
  return (payload: unknown) => {
    const next = JSON.stringify(payload)
    if (body !== next) {
      id = Array.from(crypto.getRandomValues(new Uint32Array(4)), n => n.toString(16).padStart(8,'0')).join('')
      body = next
    }
    return id
  }
}
