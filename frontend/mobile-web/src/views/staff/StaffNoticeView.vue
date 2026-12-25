<script setup lang="ts">
import { useRouter } from 'vue-router';
import { safeBack } from '@/utils/navigation';

const router = useRouter();

function goBack() {
  safeBack(router, '/staff/profile');
}
</script>

<template>
  <div class="staff-notice-page">
    <section class="notice-banner">
      <h2 class="banner-title">服务须知</h2>
    </section>

    <section class="elder-card notice-card">
      <h3 class="elder-section-heading card-heading">上门</h3>
      <ul class="notice-list">
        <li>按预约时段准时到达；如遇延误，提前致电老人或家属说明到达时间。</li>
        <li>穿着整洁工作服并佩戴工牌，带齐防护与服务用品。</li>
        <li>轻敲门、主动亮明身份，入户换鞋或穿鞋套。</li>
        <li>服务后整理现场物品，向老人确认无遗漏再离开。</li>
      </ul>
    </section>

    <section class="elder-card notice-card">
      <h3 class="elder-section-heading card-heading">签到</h3>
      <ul class="notice-list">
        <li>出发前点击「我已出发」，到达现场后先拍照签到；未获取定位时仍可拍照签到。</li>
        <li>按实际节点提交完工并填写不少于 10 字的服务总结；发现隐患或异常在异常说明中记录。</li>
      </ul>
    </section>

    <section class="elder-card notice-card">
      <h3 class="elder-section-heading card-heading">异常</h3>
      <ul class="notice-list">
        <li><strong>老人不在家：</strong>先致电老人或紧急联系人；无人接听时立即报备社区调度员，勿擅自结束订单。</li>
        <li><strong>老人身体不适：</strong>立即停止服务，协助坐卧休息并保持通风，联系家属和社区调度员。</li>
        <li><strong>拒绝服务：</strong>礼貌撤离，不得强行入户或争执，记录情况后向社区调度员反馈。</li>
        <li><strong>地址有误：</strong>先致电老人或联系人核对门牌；仍无法确认时联系社区调度员。</li>
      </ul>
    </section>

    <section class="elder-card notice-card is-emergency">
      <h3 class="elder-section-heading card-heading is-danger-title">急救</h3>
      <ul class="notice-list">
        <li>遇晕厥、呼吸困难、剧烈胸痛、严重跌伤出血等危及生命情况，<strong>立即拨打 120</strong>。</li>
        <li>系统不替代专业医疗急救响应。</li>
        <li>拨打 120 后立即电话通知社区调度员和家属，并在确保安全的前提下现场守候至医护或家人到达。</li>
      </ul>
    </section>

    <van-button plain type="primary" size="large" block round @click="goBack">
      返回我的
    </van-button>
  </div>
</template>

<style scoped>
.staff-notice-page {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.notice-banner {
  padding: 1.1rem 1.15rem;
  border-radius: 16px;
  background: var(--elder-hero-gradient);
  color: #ffffff;
}

.banner-title {
  margin: 0;
  font-size: var(--elder-scale-hero);
  font-weight: 700;
  line-height: 1.25;
}

.banner-desc {
  margin: 0.35rem 0 0;
  font-size: var(--elder-scale-body);
  line-height: 1.5;
  color: rgba(255, 255, 255, 0.92);
}

.notice-card {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
}

.notice-card.is-emergency {
  border: 2px solid #dc2626;
  background-color: #fef2f2;
}

.card-heading {
  margin: 0;
}

.card-heading.is-danger-title {
  color: #b91c1c;
}

.notice-list {
  margin: 0;
  padding-left: 1.2rem;
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
  font-size: var(--elder-scale-body);
  line-height: 1.6;
  color: var(--elder-text-primary);
}

.notice-list li {
  word-break: break-word;
}
</style>
