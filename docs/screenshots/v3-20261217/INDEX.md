# 颐邻云系统界面截图索引（批次 `v3-20261217`）

> **本批用途**：任务 39–41（`AREA_ADMIN` 区域管理员多社区隔离、自助注册、上下级建号链路、区域概览、我的社区与多社区运营看板）实机联调验收截图。
> **与 v2 的关系**：`docs/screenshots/v2-20261210/` 保留既有全模块业务功能与移动端适老化截图；本批聚焦区域管理员与社区调度员双角色改造后新增及重构的管理端页面。

- **截图日期**：`2026-12-17`
- **批次号**：`v3`（目录 `docs/screenshots/v3-20261217/`）
- **运行端口**：后端 `http://127.0.0.1:8080`（`dev` profile）、管理端 `http://127.0.0.1:5173`
- **视口与倍率**：桌面端 `1440×900 @2x`

| 文件名 | 页面名称 | 截图账号 | 说明 |
|---|---|---|---|
| `01-register.png` | 区域管理员自助注册页 | 未登录 | 展示社区名称与一次性算术验证码表单（`/register`） |
| `02-login.png` | 管理端登录页 | 未登录 | 底部包含「注册区域管理员」自助注册入口（`/login`） |
| `03-area-overview.png` | 区域概览 | `admin` | 区域治理指标、绑定社区卡片网格与「进入看板」快捷跳转（`/platform`） |
| `04-dashboard-summary.png` | 运营看板（全部社区汇总） | `admin` | 顶部选择器选「全部我的社区（2）」，自动隐藏「人员负荷 Top 5」并展示社区对比（`/dashboard`） |
| `05-dashboard-single.png` | 运营看板（单社区下钻） | `admin` | 选中「颐邻·阳光社区」，完整展示「人员负荷 Top 5」等 4 张 ECharts 图表（`/dashboard?communityId=1`） |
| `06-my-communities.png` | 我的社区管理页 | `admin` | 区域管理员专属页面，展示名下绑定社区及「新建社区」弹窗入口（`/communities`） |
| `07-dispatcher-manage.png` | 调度员管理 | `admin` | 区域管理员视角下的 `/system/users` 展示「调度员管理」，仅允许在绑定社区创建调度员 |
| `08-member-manage.png` | 成员管理 | `staff01` | 社区调度员视角下的 `/system/users` 展示「成员管理」，锁定本社区管理服务人员与居民账号 |

## 端到端自动核验结果

- Captured 01-register.png
- Captured 02-login.png & verified 注册区域管理员 link
- Registered new AREA_ADMIN e2e_area_188425 with community 颐邻·测试一区188425
- Verified newly registered AREA_ADMIN landed on /platform showing 1 community
- Verified /system/roles hidden from sidebar & direct visit blocked -> /403
- Created 2nd community 颐邻·测试二区188425; header badge updated live to 2 个社区
- Verified dashboard scope switch, Top5 summary toggle, and localStorage/query reload persistence
- Captured 03-area-overview.png
- Captured 04-dashboard-summary.png
- Captured 05-dashboard-single.png (canvasCount=4)
- Captured 06-my-communities.png
- Captured 07-dispatcher-manage.png
- Captured 08-member-manage.png
