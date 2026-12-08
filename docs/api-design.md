# 颐邻云 —— API 接口设计文档

## 1. 通用约定

- **基础前缀**：`/api/v1`
- **认证方式**：除登录与健康检查外，所有请求需在 Header 中携带 `Authorization: Bearer <JWT_TOKEN>`
- **统一响应格式 `Result<T>`**：
  ```json
  {
    "code": 200,
    "message": "操作成功",
    "data": {},
    "timestamp": 1765160000000
  }
  ```
- **状态码约定**：
  - `200`：业务处理成功
  - `400`：参数校验失败 / 请求体格式错误
  - `401`：未登录 / Token 无效 / Token 已过期或已登出
  - `403`：已登录但缺少对应角色或权限码
  - `404`：资源不存在
  - `409`：业务状态冲突或唯一约束冲突（如用户名已存在）
  - `500`：服务端未知异常

## 2. 第一阶段已实现接口清单

### 2.1 认证模块 (`AuthController`)

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| `POST` | `/api/v1/auth/login` | 公开 | 用户名密码登录，校验状态并签发 JWT |
| `POST` | `/api/v1/auth/logout` | 已登录 | 吊销当前 JWT（写入黑名单）并记录退出日志 |
| `GET` | `/api/v1/auth/me` | 已登录 | 获取当前用户资料、所属社区、角色与权限编码集合 |

### 2.2 系统健康与看板 (`SystemDashboardController`)

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| `GET` | `/api/v1/health` | 公开 | 检查应用与数据库连通状态 |
| `GET` | `/api/v1/dashboard/overview` | `dashboard:view` | 返回真实用户统计、角色分布、社区数及最近操作日志 |

### 2.3 用户管理 (`SysUserController`)

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| `GET` | `/api/v1/system/users` | `system:user:list` | 分页查询用户（支持 `keyword`、`status`、`roleCode`） |
| `GET` | `/api/v1/system/users/{id}` | `system:user:list` | 查询用户详情及关联角色 |
| `POST` | `/api/v1/system/users` | `system:user:create` | 新增用户并分配角色（密码 BCrypt 加密） |
| `PUT` | `/api/v1/system/users/{id}` | `system:user:update` | 更新用户基本资料、所属社区及角色 |
| `PATCH` | `/api/v1/system/users/{id}/status` | `system:user:update` | 启用/禁用账号（禁止禁用当前登录账号） |
| `DELETE` | `/api/v1/system/users/{id}` | `system:user:delete` | 逻辑删除用户（禁止删除 `admin` 与本人） |

### 2.4 角色与权限 (`SysRoleController` & `SysPermissionController`)

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| `GET` | `/api/v1/system/roles` | `system:role:list` | 查询所有角色及关联用户数、已绑定权限 ID 列表 |
| `POST` | `/api/v1/system/roles` | `system:role:create` | 新增角色 |
| `PUT` | `/api/v1/system/roles/{id}` | `system:role:update` | 修改角色名称与描述 |
| `PUT` | `/api/v1/system/roles/{id}/permissions` | `system:role:assign` | 为角色分配权限集合（事务替换） |
| `DELETE` | `/api/v1/system/roles/{id}` | `system:role:delete` | 逻辑删除自定义角色（内置角色与有关联用户的角色禁止删除） |
| `GET` | `/api/v1/system/permissions` | `system:permission:view` 或 `system:role:list` | 获取全部权限字典（树形或列表展示） |

### 2.5 社区基础信息 (`CommunityController`)

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| `GET` | `/api/v1/system/communities` | 已登录 | 获取启用社区列表（用于用户表单与业务筛选下拉） |

### 2.6 服务项目目录 (`ServiceItemController`)

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| `GET` | `/api/v1/service-items` | `service:item:list` | 按当前登录用户社区范围查询已上架服务项目（支持 `category`、`keyword`） |
| `GET` | `/api/v1/service-items/categories` | `service:item:list` | 统计当前社区可用服务分类及对应项目数 |

## 3. 第二至四阶段规划接口（预留）

- **二阶段**：`/api/v1/elders/**`（老人档案、家属关系绑定、需求辅助评估）、`/api/v1/service-items/**`、`/api/v1/staff/**`（服务人员、技能、排班）
- **三阶段**：`/api/v1/orders/**`（预约提交、审核、候选人员推荐、派单、接单/拒单、执行记录、确认完工、评价）
- **四阶段**：`/api/v1/emergencies/**`、`/api/v1/notifications/**`、`/api/v1/analytics/**`
