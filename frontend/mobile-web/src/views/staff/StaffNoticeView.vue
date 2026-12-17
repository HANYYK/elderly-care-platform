<script setup lang="ts">
import { useRouter } from 'vue-router';

const router = useRouter();

function goBack() {
  if (window.history.length > 1) {
    router.back();
  } else {
    router.replace('/staff/profile');
  }
}
</script>

<template>
  <div class="staff-notice-page">
    <section class="notice-banner">
      <h2 class="banner-title">上门服务作业须知</h2>
      <p class="banner-desc">请在一线服务前熟知以下规范，保障老人安全与服务留痕</p>
    </section>

    <section class="elder-card notice-card">
      <h3 class="elder-section-heading card-heading">一、上门服务礼仪</h3>
      <ul class="notice-list">
        <li>
          <strong>准时上门：</strong>按预约时段提前规划路线；如遇路况延误，提前致电老人或家属说明到场时间。
        </li>
        <li>
          <strong>规范着装：</strong>穿着整洁工作服并佩戴工牌，保持个人卫生，携带必备防护与服务用品。
        </li>
        <li>
          <strong>进门问候：</strong>轻敲门、主动亮明身份并问候老人，入户注意换鞋或穿好鞋套。
        </li>
        <li>
          <strong>离开道别：</strong>服务完成后整理好现场物品，向老人确认无遗漏后礼貌道别。
        </li>
      </ul>
    </section>

    <section class="elder-card notice-card">
      <h3 class="elder-section-heading card-heading">二、签到与凭证</h3>
      <ul class="notice-list">
        <li>
          <strong>到达拍照签到：</strong>抵达服务地址后，第一时间拍摄现场签到照片并提交上门签到；若定位未获取到，仍可直接拍照完成签到。
        </li>
        <li>
          <strong>如实填写执行记录：</strong>服务完成后如实填写不少于 10 个字的服务总结；发现居家安全隐患或身体异常变化时，在异常说明中如实备注。
        </li>
        <li>
          <strong>节点按实留痕：</strong>接单、出发、到达签到、完工提交按真实时间节点操作，方便社区调度与家属实时了解进度。
        </li>
      </ul>
    </section>

    <section class="elder-card notice-card">
      <h3 class="elder-section-heading card-heading">三、现场异常处置</h3>
      <ul class="notice-list">
        <li>
          <strong>老人不在家：</strong>先致电老人或紧急联系人确认去向；如仍无人响应，立即联系社区调度员报备并听从安排，勿擅自结束订单。
        </li>
        <li>
          <strong>老人身体不适：</strong>立即停止服务操作，协助老人平稳坐卧休息并保持环境通风，第一时间联系家属与社区调度员评估处理。
        </li>
        <li>
          <strong>老人或家属拒绝服务：</strong>保持冷静礼貌、尊重老人意愿，不得强行入户或发生争执；现场记录情况并立即向社区调度员反馈处理。
        </li>
        <li>
          <strong>地址信息有误：</strong>先核对订单详情并致电老人或联系人确认准确门牌；若仍无法确认位置，立即联系社区调度员协助核实。
        </li>
      </ul>
    </section>

    <section class="elder-card notice-card is-emergency">
      <h3 class="elder-section-heading card-heading is-danger-title">四、应急与边界</h3>
      <ul class="notice-list">
        <li>
          <strong>生命危险先打 120：</strong>遇突发晕厥、呼吸困难、剧烈胸痛、严重跌伤出血等危及生命的情况，<strong>立即拨打 120 急救电话</strong>，切勿延误救治时机。
        </li>
        <li>
          <strong>系统不替代急救：</strong>本系统仅用于社区居家养老服务调度与过程留痕，<strong>不具备也不替代任何专业医疗急救响应</strong>。
        </li>
        <li>
          <strong>随后告知社区：</strong>完成 120 呼救后，第一时间电话同步社区调度员与老人家属，并在确保安全的前提下现场守候至医护或家人接手。
        </li>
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
