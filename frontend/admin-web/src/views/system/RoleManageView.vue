<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue';
import { ElMessage, type TreeInstance } from 'element-plus';
import { Key, Refresh } from '@element-plus/icons-vue';
import {
  DataScopeLabelMap,
  type PermissionVO,
  type RoleVO,
} from '@shared/index';
import { assignRolePermissionsApi, listPermissionsApi, listRolesApi } from '@/api/system';

interface PermTreeNode extends PermissionVO {
  children: PermTreeNode[];
}

const PermTypeLabelMap: Record<string, string> = {
  MENU: '菜单',
  BUTTON: '按钮',
  API: '接口',
};

const loading = ref(false);
const saving = ref(false);
const roleList = ref<RoleVO[]>([]);
const permissionList = ref<PermissionVO[]>([]);

const drawerVisible = ref(false);
const activeRole = ref<RoleVO | null>(null);
const treeRef = ref<TreeInstance>();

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

async function loadData() {
  loading.value = true;
  try {
    const [rolesRes, permsRes] = await Promise.all([listRolesApi(), listPermissionsApi()]);
    roleList.value = rolesRes.data;
    permissionList.value = permsRes.data;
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

async function savePermissions() {
  if (!activeRole.value || !treeRef.value) return;
  const checkedKeys = treeRef.value.getCheckedKeys() as number[];
  saving.value = true;
  try {
    await assignRolePermissionsApi(activeRole.value.id, checkedKeys);
    ElMessage.success(`已更新「${activeRole.value.roleName}」权限配置`);
    drawerVisible.value = false;
    await loadData();
  } finally {
    saving.value = false;
  }
}

onMounted(loadData);
</script>

<template>
  <div class="page-wrap">
    <section class="header-bar yilin-card">
      <div>
        <h2 class="section-title">角色与数据范围配置</h2>
        <p class="section-sub">管理业务角色的功能权限与数据访问范围</p>
      </div>
      <el-button :icon="Refresh" @click="loadData">刷新列表</el-button>
    </section>

    <section class="table-card yilin-card">
      <el-table v-loading="loading" :data="roleList" stripe style="width: 100%">
        <el-table-column prop="roleCode" label="角色编码" width="130" />
        <el-table-column prop="roleName" label="角色名称" width="150" />
        <el-table-column label="数据范围" width="170">
          <template #default="{ row }">
            <el-tag size="small" type="info" effect="plain">
              {{ DataScopeLabelMap[row.dataScope] ?? row.dataScope }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="95" align="center">
          <template #default="{ row }">
            <el-tag :type="row.isBuiltin === 1 ? 'success' : 'warning'" size="small">
              {{ row.isBuiltin === 1 ? '系统内置' : '自定义' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="userCount" label="关联用户" width="95" align="center" />
        <el-table-column label="已授权数" width="95" align="center">
          <template #default="{ row }">{{ row.permissionIds?.length ?? 0 }}</template>
        </el-table-column>
        <el-table-column prop="description" label="职责说明" min-width="220" show-overflow-tooltip />
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button
              v-permission="'system:role:assign'"
              link
              type="primary"
              :icon="Key"
              @click="openPermissionDrawer(row)"
            >
              配置权限
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <el-drawer
      v-model="drawerVisible"
      :title="`配置权限 · ${activeRole?.roleName ?? ''}`"
      size="440px"
    >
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
            <el-tag size="small" effect="plain">{{ PermTypeLabelMap[data.permType] ?? data.permType }}</el-tag>
          </span>
        </template>
      </el-tree>

      <template #footer>
        <el-button @click="drawerVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="savePermissions">保存授权</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<style scoped>
.page-wrap {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.header-bar {
  padding: 16px 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.section-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}

.section-sub {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--yilin-text-muted);
}

.table-card {
  padding: 16px 20px;
}

.perm-node {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
</style>
