<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox, type TreeInstance } from 'element-plus';
import { Check, Key, Refresh, Search } from '@element-plus/icons-vue';
import PageContainer from '@/components/PageContainer.vue';
import FilterCard from '@/components/FilterCard.vue';
import {
  DataScopeLabelMap,
  type PermissionVO,
  type RoleVO,
} from '@shared/index';
import { assignRolePermissionsApi, listPermissionsApi, listRolesApi } from '@/api/system';
import { useAuthStore } from '@/stores/auth';

const authStore = useAuthStore();

interface PermTreeNode extends PermissionVO {
  children: PermTreeNode[];
}

interface MatrixGroupRow {
  rowKey: string;
  isGroupHeader: true;
  moduleKey: string;
  moduleLabel: string;
  count: number;
}

interface MatrixPermRow extends PermissionVO {
  rowKey: string;
  isGroupHeader: false;
  moduleKey: string;
  moduleLabel: string;
  isChild: boolean;
  isDiff: boolean;
}

type MatrixRow = MatrixGroupRow | MatrixPermRow;

const MODULE_DEFINITIONS = [
  { key: 'DASHBOARD_SYSTEM', label: '看板与系统管理' },
  { key: 'ELDER_FAMILY', label: '老人与家属域' },
  { key: 'SERVICE_STAFF', label: '服务与排班域' },
  { key: 'ORDER_EXEC', label: '服务订单与履约' },
  { key: 'EMERGENCY_NOTIFY', label: '应急与通知统计' },
] as const;

const PermTypeLabelMap: Record<string, string> = {
  MENU: '菜单',
  BUTTON: '按钮',
  API: '接口',
};

const loading = ref(false);
const saving = ref(false);
const roleList = ref<RoleVO[]>([]);
const permissionList = ref<PermissionVO[]>([]);

const filter = reactive({
  keyword: '',
  moduleKey: '',
  diffOnly: false,
});

const drawerVisible = ref(false);
const activeRole = ref<RoleVO | null>(null);
const treeRef = ref<TreeInstance>();

function resolveModule(permCode: string): { key: string; label: string } {
  if (permCode.startsWith('dashboard:') || permCode.startsWith('system:')) {
    return { key: 'DASHBOARD_SYSTEM', label: '看板与系统管理' };
  }
  if (permCode.startsWith('elder:')) {
    return { key: 'ELDER_FAMILY', label: '老人与家属域' };
  }
  if (permCode.startsWith('service:') || permCode.startsWith('staff:')) {
    return { key: 'SERVICE_STAFF', label: '服务与排班域' };
  }
  if (permCode.startsWith('order:')) {
    return { key: 'ORDER_EXEC', label: '服务订单与履约' };
  }
  return { key: 'EMERGENCY_NOTIFY', label: '应急与通知统计' };
}

const permissionTree = computed<PermTreeNode[]>(() => {
  const map = new Map<number, PermTreeNode>();
  const roots: PermTreeNode[] = [];
  for (const item of permissionList.value) {
    map.set(item.id, { ...item, children: [] });
  }
  for (const node of map.values()) {
    if (node.parentId === 0 || !map.has(node.parentId)) {
      roots.push(node);
    } else {
      map.get(node.parentId)!.children.push(node);
    }
  }
  return roots;
});

const rolePermSetMap = computed(() => {
  const map = new Map<number, Set<number>>();
  for (const role of roleList.value) {
    map.set(role.id, new Set(role.permissionIds ?? []));
  }
  return map;
});

const matrixRows = computed<MatrixRow[]>(() => {
  const kw = filter.keyword.trim().toLowerCase();
  const totalRoles = roleList.value.length;

  const grouped = new Map<string, MatrixPermRow[]>();
  for (const mod of MODULE_DEFINITIONS) {
    grouped.set(mod.key, []);
  }

  const sortedPerms = [...permissionList.value].sort((a, b) => {
    if (a.sortOrder !== b.sortOrder) return a.sortOrder - b.sortOrder;
    return a.id - b.id;
  });

  for (const perm of sortedPerms) {
    const mod = resolveModule(perm.permCode);
    if (filter.moduleKey && mod.key !== filter.moduleKey) continue;

    if (kw) {
      const hitName = perm.permName.toLowerCase().includes(kw);
      const hitCode = perm.permCode.toLowerCase().includes(kw);
      if (!hitName && !hitCode) continue;
    }

    let grantedCount = 0;
    for (const role of roleList.value) {
      if (rolePermSetMap.value.get(role.id)?.has(perm.id)) {
        grantedCount += 1;
      }
    }
    const isDiff = totalRoles > 1 && grantedCount > 0 && grantedCount < totalRoles;
    if (filter.diffOnly && !isDiff) continue;

    const list = grouped.get(mod.key) ?? [];
    list.push({
      ...perm,
      rowKey: `perm-${perm.id}`,
      isGroupHeader: false,
      moduleKey: mod.key,
      moduleLabel: mod.label,
      isChild: perm.parentId !== 0,
      isDiff,
    });
    grouped.set(mod.key, list);
  }

  const rows: MatrixRow[] = [];
  for (const mod of MODULE_DEFINITIONS) {
    const items = grouped.get(mod.key) ?? [];
    if (items.length === 0) continue;
    rows.push({
      rowKey: `group-${mod.key}`,
      isGroupHeader: true,
      moduleKey: mod.key,
      moduleLabel: mod.label,
      count: items.length,
    });
    rows.push(...items);
  }
  return rows;
});

const visiblePermCount = computed(
  () => matrixRows.value.filter((row) => !row.isGroupHeader).length,
);

function hasRolePerm(roleId: number, permId: number): boolean {
  return rolePermSetMap.value.get(roleId)?.has(permId) ?? false;
}

function matrixSpanMethod({ row, columnIndex }: { row: MatrixRow; columnIndex: number }) {
  if (!row.isGroupHeader) {
    return { rowspan: 1, colspan: 1 };
  }
  if (columnIndex === 0) {
    return { rowspan: 1, colspan: 3 };
  }
  if (columnIndex === 1 || columnIndex === 2) {
    return { rowspan: 0, colspan: 0 };
  }
  return { rowspan: 1, colspan: 1 };
}

function matrixRowClassName({ row }: { row: MatrixRow }): string {
  if (row.isGroupHeader) return 'matrix-group-row';
  if (filter.diffOnly && row.isDiff) return 'matrix-diff-row';
  return '';
}

function handleResetFilter() {
  filter.keyword = '';
  filter.moduleKey = '';
  filter.diffOnly = false;
}

async function loadData() {
  loading.value = true;
  try {
    const [rolesRes, permsRes] = await Promise.all([listRolesApi(), listPermissionsApi()]);
    roleList.value = rolesRes.data;
    permissionList.value = permsRes.data;
  } catch {
    // 统一由拦截器提示
  } finally {
    loading.value = false;
  }
}

async function openPermissionDrawer(role: RoleVO) {
  activeRole.value = role;
  drawerVisible.value = true;
  await nextTick();
  treeRef.value?.setCheckedKeys(role.permissionIds ?? []);
}

function handleCheckAll(checked: boolean) {
  if (!treeRef.value) return;
  treeRef.value.setCheckedKeys(checked ? permissionList.value.map((p) => p.id) : []);
}

function handleToggleModule(moduleKey: string) {
  if (!treeRef.value) return;
  const current = new Set(treeRef.value.getCheckedKeys() as number[]);
  const modPermIds = permissionList.value
    .filter((p) => resolveModule(p.permCode).key === moduleKey)
    .map((p) => p.id);
  const allChecked = modPermIds.length > 0 && modPermIds.every((id) => current.has(id));
  for (const id of modPermIds) {
    if (allChecked) {
      current.delete(id);
    } else {
      current.add(id);
    }
  }
  treeRef.value.setCheckedKeys(Array.from(current));
}

async function savePermissions() {
  if (!activeRole.value || !treeRef.value) return;
  try {
    await ElMessageBox.confirm(
      `确认保存角色「${activeRole.value.roleName}」的权限配置吗？该操作影响全平台该角色下的所有账号。`,
      '全平台权限变更确认',
      {
        type: 'warning',
        confirmButtonText: '确认保存',
        cancelButtonText: '取消',
      },
    );
  } catch {
    return;
  }
  const checkedKeys = treeRef.value.getCheckedKeys() as number[];
  saving.value = true;
  try {
    await assignRolePermissionsApi(activeRole.value.id, checkedKeys);
    if (authStore.roles.includes(activeRole.value.roleCode)) {
      await authStore.fetchCurrentUser();
    }
    ElMessage.success(`已更新「${activeRole.value.roleName}」权限配置`);
    drawerVisible.value = false;
    await loadData();
  } catch {
    // 统一由 http 拦截器提示
  } finally {
    saving.value = false;
  }
}

onMounted(loadData);
</script>

<template>
  <PageContainer
    title="角色权限矩阵"
    description="对比各内置与自定义角色的功能权限边界并配置授权"
  >
    <template #actions>
      <el-button :icon="Refresh" :loading="loading" @click="loadData">刷新矩阵</el-button>
    </template>

    <el-alert
      v-if="!authStore.hasPermission('system:role:assign')"
      type="info"
      :closable="false"
      show-icon
      title="角色为系统内置，不可修改"
      style="margin-bottom: 14px"
    />

    <FilterCard>
      <el-input
        v-model="filter.keyword"
        placeholder="搜索权限名称或编码"
        clearable
        style="width: 220px"
      >
        <template #prefix>
          <el-icon><Search /></el-icon>
        </template>
      </el-input>

      <el-select
        v-model="filter.moduleKey"
        placeholder="全部功能域"
        clearable
        style="width: 170px"
      >
        <el-option
          v-for="mod in MODULE_DEFINITIONS"
          :key="mod.key"
          :label="mod.label"
          :value="mod.key"
        />
      </el-select>

      <el-checkbox v-model="filter.diffOnly">仅显示差异权限</el-checkbox>

      <template #actions>
        <span class="matrix-summary num-tabular">
          当前展示 {{ visiblePermCount }} / {{ permissionList.length }} 项权限 · {{ roleList.length }} 个角色
        </span>
        <el-button :icon="Refresh" @click="handleResetFilter">重置筛选</el-button>
      </template>
    </FilterCard>

    <section class="matrix-card yilin-card">
      <el-table
        v-loading="loading"
        :data="matrixRows"
        row-key="rowKey"
        size="default"
        :span-method="matrixSpanMethod"
        :row-class-name="matrixRowClassName"
        max-height="640"
        style="width: 100%"
      >
        <el-table-column label="权限名称" min-width="195" fixed="left" show-overflow-tooltip>
          <template #default="{ row }">
            <div v-if="row.isGroupHeader" class="group-header-cell">
              <span class="group-bar" aria-hidden="true" />
              <span class="group-title">{{ row.moduleLabel }}</span>
              <span class="group-count num-tabular">{{ row.count }} 项</span>
            </div>
            <div v-else class="perm-name-cell" :class="{ 'is-child': row.isChild }">
              <span v-if="row.isChild" class="child-indent" aria-hidden="true">└</span>
              <span>{{ row.permName }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="权限编码" min-width="195" fixed="left" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="!row.isGroupHeader" class="mono-code">{{ row.permCode }}</span>
          </template>
        </el-table-column>

        <el-table-column label="类型" width="84" fixed="left" align="center">
          <template #default="{ row }">
            <span v-if="!row.isGroupHeader" class="perm-type-badge">
              {{ PermTypeLabelMap[row.permType] ?? row.permType }}
            </span>
          </template>
        </el-table-column>

        <el-table-column
          v-for="role in roleList"
          :key="role.id"
          min-width="165"
          align="center"
        >
          <template #header>
            <div class="role-col-head">
              <div class="role-head-top">
                <span class="role-head-name">{{ role.roleName }}</span>
                <el-tag
                  size="small"
                  :type="role.isBuiltin === 1 ? 'info' : 'warning'"
                  effect="plain"
                >
                  {{ role.isBuiltin === 1 ? '内置' : '自定义' }}
                </el-tag>
              </div>
              <div class="role-head-sub">
                <span class="mono-code">{{ role.roleCode }}</span>
                <span>·</span>
                <span>{{ DataScopeLabelMap[role.dataScope] ?? role.dataScope }}</span>
              </div>
              <div class="role-head-meta num-tabular">
                <span>{{ role.userCount }} 人</span>
                <span>·</span>
                <span>{{ role.permissionIds?.length ?? 0 }} 项权限</span>
              </div>
              <el-button
                v-permission="'system:role:assign'"
                link
                type="primary"
                size="small"
                :icon="Key"
                class="role-config-btn"
                @click.stop="openPermissionDrawer(role)"
              >
                配置权限
              </el-button>
            </div>
          </template>

          <template #default="{ row }">
            <template v-if="!row.isGroupHeader">
              <span
                v-if="hasRolePerm(role.id, row.id)"
                class="perm-granted"
                :title="`${role.roleName} 已授予 ${row.permName}`"
              >
                <el-icon><Check /></el-icon>
              </span>
              <span v-else class="perm-none" aria-label="未授权">—</span>
            </template>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <el-drawer
      v-model="drawerVisible"
      :title="`配置权限 · ${activeRole?.roleName ?? ''}`"
      size="460px"
    >
      <div class="drawer-content">
        <el-alert
          v-if="activeRole?.roleCode === 'AREA_ADMIN'"
          type="info"
          :closable="false"
          show-icon
          title="区域管理员需保留看板、用户管理、角色列表权限以防基础功能锁死。"
        />

        <div class="quick-actions">
          <div class="quick-row">
            <span class="quick-label">快捷操作：</span>
            <el-button size="small" @click="handleCheckAll(true)">全选</el-button>
            <el-button size="small" @click="handleCheckAll(false)">清空</el-button>
          </div>
          <div class="quick-modules">
            <el-button
              v-for="mod in MODULE_DEFINITIONS"
              :key="mod.key"
              size="small"
              plain
              @click="handleToggleModule(mod.key)"
            >
              {{ mod.label }}
            </el-button>
          </div>
        </div>

        <el-tree
          ref="treeRef"
          :data="permissionTree"
          node-key="id"
          show-checkbox
          check-strictly
          default-expand-all
          :props="{ label: 'permName', children: 'children' }"
        >
          <template #default="{ data }">
            <span class="perm-node">
              <span>{{ data.permName }}</span>
              <span class="perm-type-badge">{{ PermTypeLabelMap[data.permType] ?? data.permType }}</span>
            </span>
          </template>
        </el-tree>
      </div>

      <template #footer>
        <el-button @click="drawerVisible = false">取消</el-button>
        <el-button v-permission="'system:role:assign'" type="primary" :loading="saving" @click="savePermissions">保存授权</el-button>
      </template>
    </el-drawer>
  </PageContainer>
</template>

<style scoped>
.matrix-summary {
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-muted);
}

.matrix-card {
  padding: var(--yilin-space-4);
  min-width: 0;
}

.group-header-cell {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.group-bar {
  width: 3px;
  height: 14px;
  border-radius: 2px;
  background-color: var(--el-color-primary);
}

.group-count {
  font-size: var(--yilin-font-xs);
  font-weight: 500;
  color: var(--yilin-text-muted);
}

.perm-name-cell {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--yilin-text-primary);
}

.perm-name-cell.is-child {
  padding-left: 10px;
  color: var(--yilin-text-secondary);
}

.child-indent {
  color: var(--yilin-text-muted);
  font-size: 12px;
}

.perm-type-badge {
  display: inline-block;
  padding: 1px 6px;
  border-radius: 4px;
  background-color: #f1f5f9;
  color: var(--yilin-text-secondary);
  font-size: 11px;
}

.role-col-head {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 4px 0;
  line-height: 1.3;
}

.role-head-top {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.role-head-name {
  font-size: var(--yilin-font-sm);
  font-weight: 600;
  color: var(--yilin-text-primary);
}

.role-head-sub,
.role-head-meta {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  font-weight: 400;
  color: var(--yilin-text-muted);
}

.role-config-btn {
  margin-top: 2px;
}

.perm-granted {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background-color: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-size: 14px;
}

.perm-none {
  color: #cbd5e1;
  font-size: var(--yilin-font-sm);
}

:deep(.matrix-group-row > td) {
  background-color: #f8fafc !important;
}

:deep(.matrix-diff-row > td) {
  background-color: #fffbeb;
}

.drawer-content {
  display: flex;
  flex-direction: column;
  gap: var(--yilin-space-3);
}

.quick-actions {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: var(--yilin-space-3);
  border-radius: var(--yilin-radius-sm);
  background-color: #f8fafc;
  border: 1px solid var(--yilin-border);
}

.quick-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.quick-label {
  font-size: var(--yilin-font-xs);
  color: var(--yilin-text-secondary);
}

.quick-modules {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.perm-node {
  display: inline-flex;
  align-items: center;
  gap: var(--yilin-space-2);
}
</style>
