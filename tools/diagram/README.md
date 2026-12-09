# Mermaid 图表批量导出工具（`tools/diagram`）

本工具为独立 Node 工程，用于从仓库文档自动提取 Mermaid 代码块并离线渲染为白底高清 PNG（供毕业论文排版直接插图），**不会修改 `docs/` 下任何 `.md` 原文**。

## 扫描范围与输出规格

- **扫描源文件**：
  - `docs/architecture.md`
  - `docs/business-flows.md`
  - `docs/database-design.md`
- **输出位置**：
  - `tools/diagram/src/*.mmd`：提取出的原始 Mermaid 源码
  - `tools/diagram/mapping.json`：源文件、块序号、所属章节标题与导出文件名映射表
  - `docs/diagrams/*.png`：白底不透明 PNG（普通图宽度 `1600`，`erDiagram` 宽度 `2400`）
  - `docs/diagrams/INDEX.md`：包含转换日期、Git 提交号、源文档修改时间与论文推荐章节的完整索引

## 安装与运行

```powershell
cd d:\project\graduate\tools\diagram
npm install
npm run render
```

脚本支持幂等重复执行：每次运行前会自动清空 `docs/diagrams/*.png` 与 `tools/diagram/src/*.mmd`，避免残留旧图或重复文件。

## Windows 下 Chromium 找不到问题解决方案

`@mermaid-js/mermaid-cli` 底层依赖 Puppeteer。Windows 环境中如果 Puppeteer 自带的 Chromium 未下载或无法启动，本工具通过以下两层机制自动解决：

1. **环境变量优先**：可通过 `PUPPETEER_EXECUTABLE_PATH` 指定本机浏览器路径，例如：
   ```powershell
   $env:PUPPETEER_EXECUTABLE_PATH = "C:\Program Files\Google\Chrome\Application\chrome.exe"
   npm run render
   ```
2. **自动探测与 `puppeteer-config.json`**：`extract.mjs` 会按顺序探测本机已安装的 Chrome / Edge（`C:\Program Files\Google\Chrome\Application\chrome.exe`、`C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe` 等），自动写入 `tools/diagram/puppeteer-config.json` 并通过 `mmdc -p puppeteer-config.json` 传入，无需重复下载大型 Chromium 二进制。

## 文档同步约束

如果后续修改了 `docs/architecture.md`、`docs/business-flows.md` 或 `docs/database-design.md` 中的任何图示，请重新执行 `npm run render` 覆盖生成最新 PNG，切勿手工修图导致文档与论文插图不一致。
