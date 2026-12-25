---
version: alpha
name: Yilin Care Design System
description: 安颐云社区养老服务管理系统统一设计契约（覆盖统一门户、PC 管理双视角与移动端适老化三端）。
colors:
  primary: "#0f766e"
  primary-hover: "#115e59"
  on-primary: "#ffffff"
  primary-container: "#e7f1f0"
  on-primary-container: "#0f5f59"
  surface: "#f5f7f6"
  surface-container-low: "#eef2f1"
  surface-container: "#ffffff"
  surface-container-high: "#f0fdfa"
  on-surface: "#111827"
  on-surface-secondary: "#374151"
  on-surface-muted: "#4b5563"
  admin-sidebar: "#0f1e3a"
  on-admin-sidebar: "#f8fafc"
  admin-accent: "#1e40af"
  admin-container: "#eff6ff"
  on-admin-container: "#1e40af"
  success: "#15803d"
  success-container: "#dcfce7"
  on-success-container: "#166534"
  warning: "#b45309"
  warning-container: "#fef3c7"
  on-warning-container: "#92400e"
  danger: "#b91c1c"
  danger-container: "#fef2f2"
  on-danger-container: "#991b1b"
  info-container: "#e0f2fe"
  on-info-container: "#0369a1"
  outline: "#d1d5db"
  outline-subtle: "#e2e8f0"
typography:
  pc-title:
    fontFamily: "PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: 20px
    fontWeight: "700"
    lineHeight: 28px
  pc-heading:
    fontFamily: "PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: 16px
    fontWeight: "600"
    lineHeight: 24px
  pc-body:
    fontFamily: "PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: 14px
    fontWeight: "400"
    lineHeight: 22px
  pc-caption:
    fontFamily: "PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: 13px
    fontWeight: "400"
    lineHeight: 20px
  elder-hero:
    fontFamily: "PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: 28px
    fontWeight: "700"
    lineHeight: 38px
  elder-title:
    fontFamily: "PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: 24px
    fontWeight: "700"
    lineHeight: 34px
  elder-body:
    fontFamily: "PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: 20px
    fontWeight: "400"
    lineHeight: 31px
  elder-small:
    fontFamily: "PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: 17px
    fontWeight: "400"
    lineHeight: 26px
  family-title:
    fontFamily: "PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: 20px
    fontWeight: "700"
    lineHeight: 28px
  family-body:
    fontFamily: "PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: 17px
    fontWeight: "400"
    lineHeight: 26px
  family-small:
    fontFamily: "PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: 15px
    fontWeight: "400"
    lineHeight: 22px
rounded:
  sm: 6px
  md: 10px
  lg: 14px
  xl: 18px
  full: 9999px
spacing:
  xs: 4px
  sm: 8px
  md: 12px
  lg: 16px
  xl: 24px
  2xl: 32px
motion:
  state-change:
    duration: 160ms
    delay: 0ms
    timingFunction: cubic-bezier(0.22, 1, 0.36, 1)
  surface-enter:
    duration: 220ms
    delay: 0ms
    timingFunction: cubic-bezier(0.22, 1, 0.36, 1)
  surface-exit:
    duration: 140ms
    delay: 0ms
    timingFunction: ease-out
components:
  page-canvas:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.on-surface}"
    typography: "{typography.pc-body}"
    padding: "{spacing.xl}"
  surface-subtle:
    backgroundColor: "{colors.surface-container-low}"
    textColor: "{colors.on-surface-secondary}"
    typography: "{typography.pc-caption}"
    rounded: "{rounded.md}"
    padding: "{spacing.md}"
  card-standard:
    backgroundColor: "{colors.surface-container}"
    textColor: "{colors.on-surface}"
    typography: "{typography.pc-body}"
    rounded: "{rounded.md}"
    padding: "{spacing.lg}"
  card-highlight:
    backgroundColor: "{colors.surface-container-high}"
    textColor: "{colors.on-primary-container}"
    typography: "{typography.pc-body}"
    rounded: "{rounded.lg}"
    padding: "{spacing.lg}"
  card-muted-meta:
    backgroundColor: "{colors.surface-container}"
    textColor: "{colors.on-surface-muted}"
    typography: "{typography.pc-caption}"
  button-primary:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.on-primary}"
    typography: "{typography.pc-body}"
    rounded: "{rounded.md}"
    padding: "{spacing.md}"
  button-primary-hover:
    backgroundColor: "{colors.primary-hover}"
    textColor: "{colors.on-primary}"
  button-emergency:
    backgroundColor: "{colors.danger}"
    textColor: "{colors.on-primary}"
    typography: "{typography.elder-title}"
    rounded: "{rounded.lg}"
    padding: "{spacing.lg}"
  badge-brand:
    backgroundColor: "{colors.primary-container}"
    textColor: "{colors.on-primary-container}"
    typography: "{typography.pc-caption}"
    rounded: "{rounded.full}"
  badge-admin:
    backgroundColor: "{colors.admin-container}"
    textColor: "{colors.on-admin-container}"
    typography: "{typography.pc-caption}"
    rounded: "{rounded.full}"
  sidebar-admin:
    backgroundColor: "{colors.admin-sidebar}"
    textColor: "{colors.on-admin-sidebar}"
    typography: "{typography.pc-body}"
  button-admin-primary:
    backgroundColor: "{colors.admin-accent}"
    textColor: "{colors.on-primary}"
    typography: "{typography.pc-body}"
    rounded: "{rounded.md}"
  status-success:
    backgroundColor: "{colors.success-container}"
    textColor: "{colors.on-success-container}"
    typography: "{typography.pc-caption}"
    rounded: "{rounded.sm}"
  button-success:
    backgroundColor: "{colors.success}"
    textColor: "{colors.on-primary}"
    typography: "{typography.pc-body}"
    rounded: "{rounded.md}"
  status-warning:
    backgroundColor: "{colors.warning-container}"
    textColor: "{colors.on-warning-container}"
    typography: "{typography.pc-caption}"
    rounded: "{rounded.sm}"
  button-warning:
    backgroundColor: "{colors.warning}"
    textColor: "{colors.on-primary}"
    typography: "{typography.pc-body}"
    rounded: "{rounded.md}"
  status-danger:
    backgroundColor: "{colors.danger-container}"
    textColor: "{colors.on-danger-container}"
    typography: "{typography.pc-caption}"
    rounded: "{rounded.sm}"
  status-info:
    backgroundColor: "{colors.info-container}"
    textColor: "{colors.on-info-container}"
    typography: "{typography.pc-caption}"
    rounded: "{rounded.sm}"
  divider-strong:
    backgroundColor: "{colors.outline}"
    textColor: "{colors.on-surface}"
  divider-subtle:
    backgroundColor: "{colors.outline-subtle}"
    textColor: "{colors.on-surface}"
---

## Brand & Style

安颐云面向社区居家养老的真实照护场景，服务五类角色：区域管理员、社区调度员、老年用户、家属用户与上门服务人员。整体设计遵循 **清晰克制、温润高对比、零干扰直达业务** 原则：

- **业务界面优先可读性**：管理后台与移动端业务页直接呈现核心任务与数据，不堆砌营销型横幅、装饰性胶囊徽标、版本号印章或嵌套小卡片。
- **角色视觉分叉**：区域管理员采用深蓝治理侧栏（`#0f1e3a`），社区调度员采用净白青绿工作台；移动端老年端固定大字高对比版，家属端采用标准密度与状态色标。
- **局部克制质感**：仅在统一门户与深色品牌面板、以及浅色高不透明度吸顶/吸底栏中使用轻毛玻璃（`backdrop-filter`），严禁在老人正文或密集数据表格下使用低透明度透底玻璃。

## Colors

全系统围绕「温润青绿 + 高对比墨黑 + 语义配对容器」构建，所有正文与标签组合满足 WCAG 2.1 AA（正文 `>= 4.5:1`，老年端辅助文字目标 `>= 7:1`）：

- **品牌与交互**：主色 `primary`（`#0f766e`）配白字对比度 `5.5:1`；小号品牌文字统一使用更深的 `on-primary-container`（`#0f5f59`，在白底达 `7.5:1`）。
- **表面阶梯（Surface Ladder）**：统一画布 `surface`（`#f5f7f6`）→ 次级分区 `surface-container-low`（`#eef2f1`）→ 卡片表面 `surface-container`（`#ffffff`）→ 轻青绿提示面 `surface-container-high`（`#f0fdfa`），消除三端底色漂移。
- **强语义配对**：成功、警示、紧急危险、进行中信息全部采用 `*-container` 与 `on-*-container` 配对，不单独依赖颜色传递状态，需配合文案或图标。

## Typography

全项目仅使用 1 套无衬线中文系统字体栈（`PingFang SC, Microsoft YaHei, sans-serif`），**不引入第 3 套等宽字体**：

- **数字与编号对齐**：订单号、金额、日期与统计指标统一使用正文字体配合 `font-variant-numeric: tabular-nums` 与微字距（`letter-spacing: 0.02em`），保持表格列齐且气质统一。
- **严格字号下限**：PC 管理端与统一门户锁定 4 级刻度（`13px / 14px / 16px / 20px`），**全站首屏及正文禁止 `< 13px` 微小字号**；移动端老年端固定 `17px / 20px / 24px / 28px`，家属端固定 `15px / 17px / 20px`。
- **行宽与换行**：标题使用 `text-wrap: balance`，长段正文使用 `text-wrap: pretty`，且在深色品牌面板或轻毛玻璃表面上将正文字重抬升一级（`500`）以补偿背景对比感知。

## Layout & Spacing

基于 `4px / 8px` 基准栅格建立空间节奏，优先使用留白与 `1px` 分割线组织层级，避免“卡片内嵌套卡片”：

- **PC 管理端**：固定左侧栏 + 吸顶操作顶栏（单行紧凑布局），内容区 `20px–24px` 外边距，筛选区与表格区通过表面对比和 `16px` 间距自然分隔。
- **移动端**：外层视口框最大宽度 `480px`，老年端最小触控热区 `56px`（大按钮 `60px`），家属端最小触控热区 `48px`，保证 `390×844` 与 `320px` 缩放下均无横向溢出。
- **矮屏兼容**：门户页与登录页在 `1366×768` 桌面视口下完整呈现主登录表单，不因装饰内容把提交按钮挤出首屏。

## Elevation & Depth

采用清晰的三级高度阶梯，不靠厚重阴影制造虚假景深：

- **Level 1（画布层）**：纯色 `surface`（`#f5f7f6`）承载主区域；门户页与登录页品牌侧栏使用深青绿渐变承载视觉重心。
- **Level 2（内容卡片层）**：PC 端采用 `1px solid outline-subtle` 无重阴影；移动端采用 `0 2px 8px rgba(15, 23, 42, 0.06)` 柔和投影；深色品牌侧栏内的关键说明块可使用轻毛玻璃（`backdrop-filter: blur(16px)` + `1px solid rgba(255, 255, 255, 0.22)` 边缘高光）。
- **Level 3（浮层与吸顶层）**：弹窗/抽屉使用 `0 12px 32px rgba(15, 23, 42, 0.16)`；PC 吸顶顶栏与移动端吸底提交栏使用高不透明度浅磨砂（`rgba(255, 255, 255, 0.88)` + `backdrop-filter: blur(12px)`），既具层次又确保文字高对比。

## Shapes

圆角与业务密度匹配，同一视图内保持统一圆角家族：

- **PC 密集后台**：输入框与次级徽标 `sm`（`6px`），数据卡片与主按钮 `md`（`10px`），大弹窗与门户主容器 `lg`–`xl`（`14px–18px`）。
- **移动端适老化**：卡片统一 `lg`（`14px`），主要操作按钮使用全胶囊 `full`（`9999px`）以强化可点击暗示。

## Components

### 按钮与操作区
每个内容分区仅保留 **1 个主 CTA 按钮**；状态筛选、模式切换优先使用分段器/Tab/原生选择控件而非按钮墙。

### 徽标与标签纪律
禁止在 `<h1>`/`<h2>` 上方悬挂装饰性非交互胶囊（Eyebrow/Kicker）或版本印章（`v1.0`）；胶囊与标签样式严格保留给**真实业务状态**（待审核、进行中、紧急求助）和**角色权限身份提示**。

### 动效与无障碍
所有 CSS 过渡必须显式声明属性（严禁 `transition: all`），交互时长控制在 `140ms–220ms`（`cubic-bezier(0.22, 1, 0.36, 1)`），并全局尊重 `@media (prefers-reduced-motion: reduce)`。
