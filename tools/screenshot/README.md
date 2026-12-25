# 安颐云系统自动化截图工具（`tools/screenshot`）

本工具为独立 Playwright 工程，用于自动化采集管理端（`1440×900 @2x`）与移动端（`390×844 @3x`）全套 29 张规范截图，不改动任何业务代码与前端样式，不污染 `frontend/` 依赖。

## 首次安装

```powershell
cd d:\project\graduate\tools\screenshot
npm install
npx playwright install chromium
```

> 如网络受限无法下载 Playwright Chromium，可设置环境变量 `PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH="C:\Program Files\Google\Chrome\Application\chrome.exe"` 使用本机 Chrome。

## 前置服务准备

1. 启动本地 MySQL 8.0 并导入基础数据 + 演示数据：
   - `database/init-data.sql`
   - `database/demo-data.sql`
2. 启动三个服务：
   - 后端：`http://127.0.0.1:8080`（`dev` profile）
   - 管理端：`http://127.0.0.1:5173`
   - 移动端：`http://127.0.0.1:5174`

## 运行截图

```powershell
# 第一批（默认生成 docs/screenshots/v1-<YYYYMMDD>/）
npm run capture

# 功能冻结后重跑第二批（原样复用同一份 capture.mjs，不覆盖 v1）
$env:SHOT_VERSION = "v2-20261215"
npm run capture

# 截图同时执行像素级 WCAG 对比度 + 溢出 + 破图视觉审计（同步输出 QA-REPORT.md）
npm run capture:qa

# 独立运行多视口视觉 QA（支持 1440×900、1366×768 矮屏、390×844 移动端及弱动效模式，离线即可审计门户页）
npm run qa
```

脚本内置批次目录防覆盖保护：如果目标版本目录已存在且非空，脚本会直接报错退出，防止意外覆盖历史批次。

## 截图完成后恢复测试基线

演示数据包含 200 条模拟订单及部分演示排班/处置状态。完成截图后，如需运行后端 `mvn test` 自动化集成测试，请重新导入 `database/init-data.sql` 恢复标准测试基线。
