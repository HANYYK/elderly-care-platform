<script setup lang="ts">
import type { CommunityInfo } from '@shared/index';
import { useAuthStore } from '@/stores/auth';

defineProps<{ communities: CommunityInfo[] }>();
const selected = defineModel<number>();
const auth = useAuthStore();
</script>

<template>
  <div class="community-filter" role="group" aria-label="所属社区">
    <strong>所属社区</strong>
    <span v-if="!auth.isAreaAdmin">{{ auth.user?.communityName || '当前社区' }}</span>
    <el-select
      v-else-if="communities.length > 5"
      v-model="selected"
      placeholder="全部社区"
      aria-label="选择社区"
      filterable
      clearable
      style="width: 220px"
    >
      <el-option v-for="c in communities" :key="c.id" :label="c.communityName" :value="c.id" />
    </el-select>
    <template v-else>
      <el-button :type="selected == null ? 'primary' : 'default'"
        :aria-pressed="selected == null" @click="selected = undefined">全部社区</el-button>
      <el-button v-for="c in communities" :key="c.id"
        :type="selected === c.id ? 'primary' : 'default'"
        :aria-pressed="selected === c.id" @click="selected = c.id">{{ c.communityName }}</el-button>
    </template>
  </div>
</template>

<style scoped>
.community-filter {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  flex-basis: 100%;
}
.community-filter .el-button {
  margin: 0;
}
</style>
