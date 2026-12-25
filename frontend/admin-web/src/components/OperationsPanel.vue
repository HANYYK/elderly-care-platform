<script setup lang="ts">
import { ref, watch, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { ShiftSlotLabelMap, type ShiftSlot } from '@shared/index'
import { http } from '@/api/http'
const props=defineProps<{communityId?:number|null}>()
interface Follow {id:number;orderNo:string;attempts:number;score:number}
interface Row {communityId:number;communityName:string;today:number;finished:number;urgent:number;overdue:number;pending:number;followUps:Follow[]}
interface Gap {communityId:number;date:string;shiftSlot:ShiftSlot;orderNo:string;minutes:number;reason:string}
const rows=ref<Row[]>([])
interface AccessRecord {actorId:number;actionCode:string;objectId:number|null;purpose:string|null;rowCount:number|null;createdAt:string}
const actions:Record<string,string>={VIEW_EMERGENCY:'查看应急处置详情',VIEW_ELDER:'查看档案联系方式',VIEW_ORDER:'查看订单联系方式',EXPORT_ELDER:'导出档案',EXPORT_ORDER:'导出订单'}
const purposes:Record<string,string>={FOLLOW_UP:'回访',SCHEDULING:'排班',REPORT:'报表'}
const auditVisible=ref(false)
const auditTitle=ref('')
const auditRows=ref<AccessRecord[]>([])
const auditState=ref<'loading'|'ready'|'error'>('loading')
let auditSeq=0
watch(()=>props.communityId,()=>{auditVisible.value=false})
function clearAudit(){
  auditSeq++
  auditRows.value=[]
}
async function showAudit(row:Row){
  const request=++auditSeq
  auditTitle.value=row.communityName+' · 敏感访问记录'
  auditRows.value=[]
  auditVisible.value=true
  auditState.value='loading'
  try{
    const result=await http.get<AccessRecord[]>('/privacy/audit',{params:{communityId:row.communityId}})
    if(request!==auditSeq)return
    auditRows.value=result.data
    auditState.value='ready'
  }catch{if(request===auditSeq)auditState.value='error'}
}
const gaps=ref<Gap[]>([])
const router=useRouter()
const error=ref(false)
const loaded=ref(false)
let seq=0
async function load(recalculate=true){
  const id=++seq
  const config={params:{communityId:props.communityId??undefined}}
  try{
    const [summary,resource]=await Promise.all([http.get<Row[]>('/dashboard/workbench',config),
      recalculate||!loaded.value?http.get<Gap[]>('/dashboard/resource-gap',config):null])
    if(id!==seq)return
    rows.value=summary.data
    if(resource) gaps.value=resource.data
    error.value=false
    loaded.value=true
  }catch{if(id===seq)error.value=true}
}
let runs=0
watch(()=>props.communityId,()=>{rows.value=[];gaps.value=[];loaded.value=false;void load()},{immediate:true})
const timer=setInterval(()=>{if(!document.hidden) void load(++runs%20===0)},15000)
onUnmounted(()=>{seq++;clearInterval(timer)})
async function feedback(task:Follow,close:boolean){
  const result=await ElMessageBox.prompt('记录用户反馈和处理措施，请勿填写电话或地址',close?'关闭回访':'登记回访',
    {inputType:'textarea',inputValidator:v=>!!v.trim()&&v.length<=500||'请填写1至500字'}).catch(()=>null)
  if(!result)return
  await http.post('/follow-ups/'+task.id+'/records',{note:result.value,close})
  await load(false)
}
</script>
<template>
<section v-if="rows.length||error" class="operations yilin-card">
  <header><h3>今日履约与待办</h3><el-button text type="primary" @click="load()">重新测算</el-button></header>
  <el-alert v-if="error" type="warning" title="更新失败，已有数据可能过期" :closable="false"/>
  <article v-for="r in rows" :key="r.communityId">
    <div class="numbers">
      <strong>{{r.communityName}}</strong>
      <span>{{r.today?'今日完成 '+r.finished+' / '+r.today:'今日暂无预约'}}</span>
      <el-button link :type="r.urgent?'danger':'info'" @click="router.push({path:'/emergencies',query:{communityId:r.communityId,eventStatus:'REPORTED'}})">
        未受理求助 {{r.urgent}} · 超时 {{r.overdue}}</el-button>
      <el-button link type="primary" @click="router.push({path:'/orders',query:{communityId:r.communityId,orderStatus:'PENDING_DISPATCH'}})">待派单 {{r.pending}}</el-button>
      <span>待回访 {{r.followUps.length}}</span>
      <el-button v-permission="'privacy:audit:view'" link @click="showAudit(r)">敏感访问记录</el-button>
    </div>
    <div v-for="f in r.followUps" :key="f.id" class="line">
      <span>低评分回访 · {{f.orderNo}} · {{f.score}} 星 · 已跟进 {{f.attempts}} 次</span>
      <el-button link type="primary" @click="feedback(f,false)">登记回访</el-button>
      <el-button link @click="feedback(f,true)">关闭回访</el-button>
    </div>
  </article>
  <details><summary>未来 7 天预计缺口 · {{gaps.length}} 单，{{gaps.reduce((n,g)=>n+g.minutes,0)}} 分钟</summary>
    <p>按已审核待派单预约模拟分配，优先安排合格人员较少的订单。未计入新预约及交通时间。</p>
    <div class="line" v-for="gap in gaps" :key="gap.orderNo">
      <span>{{rows.find(x=>x.communityId===gap.communityId)?.communityName}} · {{gap.date}} {{ShiftSlotLabelMap[gap.shiftSlot]}} · {{gap.orderNo}} · {{gap.minutes}} 分钟 · {{gap.reason}}</span>
      <el-button link type="primary" @click="router.push({path:'/staff/schedules',query:{communityId:gap.communityId,dateFrom:gap.date,dateTo:gap.date,shiftSlot:gap.shiftSlot}})">查看排班</el-button>
    </div>
  </details>
  <el-dialog v-model="auditVisible" :title="auditTitle" width="min(920px,94vw)" append-to-body destroy-on-close @close="clearAudit">
    <p>展示该社区权限范围内最近 100 条记录。社区调度员仅可查看本人操作。</p>
    <el-alert v-if="auditState==='error'" type="error" title="记录加载失败，请关闭后重试" :closable="false"/>
    <el-table v-else v-loading="auditState==='loading'" :data="auditRows" max-height="440" empty-text="暂无访问记录">
      <el-table-column prop="createdAt" label="时间" min-width="180"/>
      <el-table-column prop="actorId" label="操作人 ID" width="105"/>
      <el-table-column label="操作" min-width="155"><template #default="{row}">{{actions[row.actionCode]??row.actionCode}}</template></el-table-column>
      <el-table-column label="对象 ID"><template #default="{row}">{{row.objectId??'—'}}</template></el-table-column>
      <el-table-column label="用途"><template #default="{row}">{{purposes[row.purpose]??'—'}}</template></el-table-column>
      <el-table-column label="导出条数"><template #default="{row}">{{row.rowCount??'—'}}</template></el-table-column>
    </el-table>
  </el-dialog>
</section>
</template>
<style scoped>
.operations{padding:16px 20px;margin-bottom:16px;background:var(--el-bg-color);border-radius:14px}
header,.numbers,.line{display:flex;align-items:center;gap:14px;flex-wrap:wrap}
header,.numbers{justify-content:space-between}h3{margin:0;font-size:16px}
article,details{border-top:1px solid var(--el-border-color-lighter);padding:12px 0}
.line,p{font-size:14px;color:var(--el-text-color-regular);margin-top:10px}
summary{cursor:pointer;color:var(--el-color-primary);font-weight:600}
</style>
