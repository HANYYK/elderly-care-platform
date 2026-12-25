<script setup lang="ts">
import {onMounted, ref} from 'vue'
import {pageOrdersApi} from '@/api/order'
import {ShiftSlotLabelMap, type OrderVO} from '@shared/index'
const loading=ref(false)
const refreshing=ref(false)
const failed=ref(false)
const groups=ref<{title:string,count:number,orders:OrderVO[]}[]>([])
async function refresh(silent = false){
  if(loading.value) return
  if(!silent) loading.value=true
  failed.value=false
  try {
    groups.value=await Promise.all([['IN_SERVICE','正在服务'],['DISPATCHED','等待接单'],['ACCEPTED','待上门']].map(async ([orderStatus,title])=>{
      const {data}=await pageOrdersApi({assignedToMe:true,orderStatus,pageNum:1,pageSize:100})
      const orders=data.records.slice().sort((a,b)=>a.appointmentDate.localeCompare(b.appointmentDate) ||
        ['MORNING','AFTERNOON','EVENING'].indexOf(a.appointmentSlot)-['MORNING','AFTERNOON','EVENING'].indexOf(b.appointmentSlot))
      return {title,count:data.total,orders:orders.slice(0,3)}
    }))
  } catch {failed.value=true} finally {loading.value=false; refreshing.value=false}
}
async function handlePullRefresh() {
  await refresh(true)
}
onMounted(() => {
  void refresh()
})
</script>
<template>
  <van-pull-refresh v-model="refreshing" class="board-pull-refresh" @refresh="handlePullRefresh">
    <div class="board">
      <header class="board-head">
        <h2>我的服务安排</h2>
        <van-button size="small" round :loading="loading" @click="refresh()">刷新</van-button>
      </header>
      <van-empty v-if="failed" description="未能加载任务，请刷新" />
      <section v-for="group in groups" v-else :key="group.title" class="elder-card board-group">
        <h3>{{ group.title }} · {{ group.count }}</h3>
        <p v-if="!group.count" class="board-empty">暂无任务</p>
        <van-cell
          v-for="row in group.orders"
          :key="row.id"
          is-link
          clickable
          :to="'/staff/tasks/' + row.id"
          :title="row.serviceItemName + ' · ' + row.elderName"
          :label="row.appointmentDate + ' ' + ShiftSlotLabelMap[row.appointmentSlot]"
        />
      </section>
      <van-button block round type="primary" size="large" to="/staff/tasks">查看全部任务</van-button>
    </div>
  </van-pull-refresh>
</template>
<style scoped>
.board-pull-refresh {
  min-height: 55vh;
}

.board {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.board-head {
  background: var(--elder-hero-gradient);
  color: #ffffff;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 1.15rem 1.2rem;
  border-radius: 14px;
}

.board-head h2 {
  margin: 0;
  font-size: var(--elder-scale-hero);
  font-weight: 700;
}

.board-group {
  padding: 0;
  overflow: hidden;
}

.board-group h3 {
  margin: 0;
  font-size: var(--elder-scale-title);
  color: var(--elder-brand-text);
  padding: 0.9rem 1rem 0.65rem;
}

.board-empty {
  margin: 0;
  color: var(--elder-text-muted);
  font-size: var(--elder-scale-body);
  padding: 0 1rem 0.95rem;
}
</style>
