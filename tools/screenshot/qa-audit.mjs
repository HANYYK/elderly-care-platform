#!/usr/bin/env node
/**
 * 安颐云前端自动化视觉与像素级 WCAG 对比度 QA 工具
 *
 * 借鉴 google-gemini/demolab (qa_capture.mjs) 与 google-labs-code/design.md 实践：
 * 1. 多视口矩阵校验：1440x900（标准桌面）、1366x768（常见矮屏投影）、390x844（移动端）
 * 2. 横向溢出检测（scrollWidth > innerWidth）与破图校验（naturalWidth > 0）
 * 3. 首屏微字号检查（默认下限 >= 13px）
 * 4. 真实渲染像素级 WCAG 2.1 对比度审计（穿透渐变、轻磨砂 backdrop-filter 与阴影）
 * 5. 弱动效模式回归验证（prefers-reduced-motion: reduce）
 */

import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';
import process from 'node:process';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { chromium } from 'playwright';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT_DIR = path.resolve(__dirname, '..', '..');

const ADMIN_URL = process.env.ADMIN_URL || 'http://127.0.0.1:5173';
const MOBILE_URL = process.env.MOBILE_URL || 'http://127.0.0.1:5174';
const PORTAL_HTML = path.join(ROOT_DIR, 'deploy', 'portal', 'index.html');
const DEFAULT_OUT_DIR = path.join(ROOT_DIR, 'output', 'qa-audit');

/** 等待字体加载与两帧绘制完成，避免截到未稳定画面 */
export async function waitFontsAndFrames(page) {
  await page.evaluate(async () => {
    if (document.fonts && document.fonts.ready) {
      await document.fonts.ready;
    }
    await new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)));
  });
}

/**
 * 对当前 Playwright Page 执行一次完整的 DOM + 真实像素级对比度审计
 * @param {import('playwright').Page} page
 * @param {string} label 审计项标签
 * @param {{ checkContrast?: boolean, minFontPx?: number, maxSamples?: number }} [options]
 */
export async function auditPage(page, label, options = {}) {
  const { checkContrast = true, minFontPx = 13, maxSamples = 80 } = options;
  await waitFontsAndFrames(page);

  const domStats = await page.evaluate(
    ({ minPx, limit }) => {
      const effectiveOpacity = (el) => {
        let cur = el;
        let op = 1;
        while (cur && cur.nodeType === 1) {
          const cs = getComputedStyle(cur);
          if (cs.display === 'none' || cs.visibility === 'hidden' || cs.visibility === 'collapse') {
            return 0;
          }
          op *= parseFloat(cs.opacity || '1');
          if (op <= 0.01) return 0;
          cur = cur.parentElement;
        }
        return op;
      };

      const vw = window.innerWidth;
      const vh = window.innerHeight;
      const scrollW = document.documentElement.scrollWidth;
      const overflowX = Math.max(0, Math.round(scrollW - vw));

      const overflowElements = [];
      if (overflowX > 1) {
        for (const el of document.querySelectorAll('body *')) {
          if (overflowElements.length >= 5) break;
          const r = el.getBoundingClientRect();
          if (r.width > 0 && r.right > vw + 2 && effectiveOpacity(el) > 0) {
            const cls = typeof el.className === 'string' ? el.className.trim().split(/\s+/).slice(0, 2).join('.') : '';
            overflowElements.push(`${el.tagName.toLowerCase()}${cls ? '.' + cls : ''} (right=${Math.round(r.right)})`);
          }
        }
      }

      const brokenImages = [];
      for (const img of document.querySelectorAll('img')) {
        if (effectiveOpacity(img) === 0) continue;
        if (!img.complete || img.naturalWidth === 0) {
          brokenImages.push(img.getAttribute('src') || img.alt || 'img');
        }
      }

      // 通过 1x1 canvas 将任意 CSS 颜色（含 oklch/rgba/hsl）标准化为 sRGB
      const colorCanvas = document.createElement('canvas');
      colorCanvas.width = 1;
      colorCanvas.height = 1;
      const colorCtx = colorCanvas.getContext('2d', { willReadFrequently: true });
      const parseCssColor = (cssColor) => {
        if (!colorCtx) return [0, 0, 0, 1];
        colorCtx.clearRect(0, 0, 1, 1);
        colorCtx.fillStyle = '#000000';
        colorCtx.fillStyle = cssColor;
        colorCtx.fillRect(0, 0, 1, 1);
        const [r, g, b, a] = colorCtx.getImageData(0, 0, 1, 1).data;
        return [r, g, b, Number((a / 255).toFixed(3))];
      };

      const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
      const boxes = [];
      const tinyFonts = [];
      let node;
      while ((node = walker.nextNode())) {
        const text = (node.nodeValue || '').replace(/\s+/g, ' ').trim();
        if (!text) continue;
        const el = node.parentElement;
        if (!el) continue;
        if (el.closest('[aria-hidden="true"], .sr-only, script, style, noscript')) continue;
        const op = effectiveOpacity(el);
        if (op < 0.15) continue;

        const range = document.createRange();
        range.selectNodeContents(node);
        const rect = range.getBoundingClientRect();
        if (rect.width < 2 || rect.height < 2) continue;
        // 仅审计当前视口内可见首屏文本
        if (rect.bottom <= 0 || rect.top >= vh || rect.right <= 0 || rect.left >= vw) continue;

        const cs = getComputedStyle(el);
        const fontSize = parseFloat(cs.fontSize || '14');
        const fontWeight = parseInt(cs.fontWeight || '400', 10) || 400;
        const color = parseCssColor(cs.color);
        color[3] = Number((color[3] * op).toFixed(3));

        if (fontSize < minPx - 0.1) {
          tinyFonts.push({
            text: text.slice(0, 30),
            fontSize: Number(fontSize.toFixed(1)),
            tag: el.tagName.toLowerCase(),
          });
        }

        if (boxes.length < limit) {
          boxes.push({
            text: text.slice(0, 36),
            color,
            fontSize: Number(fontSize.toFixed(1)),
            fontWeight,
            x: Math.max(0, rect.left),
            y: Math.max(0, rect.top),
            w: Math.min(vw - Math.max(0, rect.left), rect.width),
            h: Math.min(vh - Math.max(0, rect.top), rect.height),
          });
        }
      }

      const hiddenHeadings = [];
      for (const h of document.querySelectorAll('h1, h2')) {
        const r = h.getBoundingClientRect();
        if (r.width > 0 && r.height > 0 && r.top < vh && r.bottom > 0 && effectiveOpacity(h) === 0) {
          hiddenHeadings.push((h.textContent || '').trim().slice(0, 30));
        }
      }

      return {
        viewport: { width: vw, height: vh },
        overflowX,
        overflowElements,
        brokenImages,
        tinyFonts,
        hiddenHeadings,
        boxes,
      };
    },
    { minPx: minFontPx, limit: maxSamples }
  );

  let contrastSummary = {
    checked: 0,
    passed: 0,
    failed: 0,
    minRatio: null,
    failures: [],
  };

  if (checkContrast && domStats.boxes.length > 0) {
    const pngBuf = await page.screenshot({ type: 'png' });
    const pngDataUrl = `data:image/png;base64,${pngBuf.toString('base64')}`;

    contrastSummary = await page.evaluate(
      async ({ dataUrl, boxes }) => {
        const img = new Image();
        await new Promise((resolve, reject) => {
          img.onload = resolve;
          img.onerror = reject;
          img.src = dataUrl;
        });

        const canvas = document.createElement('canvas');
        canvas.width = img.width;
        canvas.height = img.height;
        const ctx = canvas.getContext('2d', { willReadFrequently: true });
        ctx.drawImage(img, 0, 0);

        const dprX = img.width / window.innerWidth;
        const dprY = img.height / window.innerHeight;

        const toLin = (c) => {
          const s = c / 255;
          return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
        };
        const lum = (r, g, b) => 0.2126 * toLin(r) + 0.7152 * toLin(g) + 0.0722 * toLin(b);
        const contrastRatio = (l1, l2) => (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);

        let checked = 0;
        let passed = 0;
        let minRatio = Infinity;
        const failures = [];

        for (const box of boxes) {
          const px0 = Math.max(0, Math.floor(box.x * dprX));
          const py0 = Math.max(0, Math.floor(box.y * dprY));
          const px1 = Math.min(img.width - 1, Math.ceil((box.x + box.w) * dprX));
          const py1 = Math.min(img.height - 1, Math.ceil((box.y + box.h) * dprY));
          if (px1 <= px0 || py1 <= py0) continue;

          // 在文字外框周围 3px 环带 + 内部四角采样真实背景像素，排除与文字前景色过于接近的像素
          const pad = Math.max(2, Math.round(3 * dprX));
          const sx0 = Math.max(0, px0 - pad);
          const sy0 = Math.max(0, py0 - pad);
          const sx1 = Math.min(img.width - 1, px1 + pad);
          const sy1 = Math.min(img.height - 1, py1 + pad);

          const samples = [];
          const stepX = Math.max(1, Math.floor((sx1 - sx0) / 12));
          const stepY = Math.max(1, Math.floor((sy1 - sy0) / 6));
          const samplePoint = (x, y) => {
            const d = ctx.getImageData(x, y, 1, 1).data;
            samples.push([d[0], d[1], d[2]]);
          };

          for (let x = sx0; x <= sx1; x += stepX) {
            samplePoint(x, sy0);
            samplePoint(x, sy1);
          }
          for (let y = sy0; y <= sy1; y += stepY) {
            samplePoint(sx0, y);
            samplePoint(sx1, y);
          }

          if (samples.length === 0) continue;

          const [fr, fg, fb, fa] = box.color;
          const nonGlyph = samples.filter(
            ([r, g, b]) => Math.abs(r - fr) + Math.abs(g - fg) + Math.abs(b - fb) > 36
          );
          const pool = nonGlyph.length >= 4 ? nonGlyph : samples;
          pool.sort((a, b) => lum(a[0], a[1], a[2]) - lum(b[0], b[1], b[2]));
          const bg = pool[Math.floor(pool.length / 2)];

          // 若文字带透明度，按 Alpha 混合到背景像素上再算对比度
          const effR = Math.round(fr * fa + bg[0] * (1 - fa));
          const effG = Math.round(fg * fa + bg[1] * (1 - fa));
          const effB = Math.round(fb * fa + bg[2] * (1 - fa));

          const ratio = contrastRatio(lum(effR, effG, effB), lum(bg[0], bg[1], bg[2]));
          const isLarge = box.fontSize >= 24 || (box.fontSize >= 18.66 && box.fontWeight >= 700);
          const threshold = isLarge ? 3.0 : 4.5;

          checked += 1;
          if (ratio < minRatio) minRatio = ratio;
          if (ratio >= threshold) {
            passed += 1;
          } else {
            failures.push({
              text: box.text,
              fontSize: box.fontSize,
              fontWeight: box.fontWeight,
              ratio: Number(ratio.toFixed(2)),
              threshold,
              fg: `rgb(${effR},${effG},${effB})`,
              bg: `rgb(${bg[0]},${bg[1]},${bg[2]})`,
            });
          }
        }

        return {
          checked,
          passed,
          failed: failures.length,
          minRatio: Number.isFinite(minRatio) ? Number(minRatio.toFixed(2)) : null,
          failures: failures.slice(0, 12),
        };
      },
      { dataUrl: pngDataUrl, boxes: domStats.boxes }
    );
  }

  const ok =
    domStats.overflowX <= 1 &&
    domStats.brokenImages.length === 0 &&
    domStats.tinyFonts.length === 0 &&
    domStats.hiddenHeadings.length === 0 &&
    contrastSummary.failed === 0;

  return {
    label,
    url: page.url(),
    viewport: domStats.viewport,
    ok,
    overflowX: domStats.overflowX,
    overflowElements: domStats.overflowElements,
    brokenImages: domStats.brokenImages,
    tinyFonts: domStats.tinyFonts,
    hiddenHeadings: domStats.hiddenHeadings,
    contrast: contrastSummary,
  };
}

/** 将多条 QA 审计记录生成 Markdown 报告 */
export function renderQaMarkdown(results, title = '安颐云前端多视口与像素级 WCAG 对比度 QA 报告') {
  const passCount = results.filter((r) => r.ok).length;
  const lines = [
    `# ${title}`,
    '',
    `- **生成时间**：\`${new Date().toISOString()}\``,
    `- **总检测项**：\`${results.length}\`，**全部通过**：\`${passCount}/${results.length}\``,
    '',
    '| 页面与视口 | 尺寸 | 横向溢出 | 破图 | <13px 微字 | 像素级 WCAG 对比度 | 最低对比度 | 结果 |',
    '|---|---:|---:|---:|---:|---|---:|---|',
  ];

  for (const r of results) {
    const vp = `${r.viewport.width}×${r.viewport.height}`;
    const contrastText =
      r.contrast.checked > 0
        ? `${r.contrast.passed}/${r.contrast.checked} 通过`
        : '未采样';
    const minRatio = r.contrast.minRatio !== null ? `${r.contrast.minRatio}:1` : '—';
    const status = r.ok ? 'PASS' : 'WARN';
    lines.push(
      `| ${r.label} | ${vp} | ${r.overflowX}px | ${r.brokenImages.length} | ${r.tinyFonts.length} | ${contrastText} | ${minRatio} | **${status}** |`
    );
  }

  const issues = results.filter((r) => !r.ok);
  if (issues.length > 0) {
    lines.push('', '## 告警明细', '');
    for (const r of issues) {
      lines.push(`### ${r.label} (${r.viewport.width}×${r.viewport.height})`);
      if (r.overflowX > 1) {
        lines.push(`- 横向溢出 \`${r.overflowX}px\`：${r.overflowElements.join('、') || '请检查容器宽度'}`);
      }
      if (r.brokenImages.length > 0) {
        lines.push(`- 破图：${r.brokenImages.join('、')}`);
      }
      if (r.tinyFonts.length > 0) {
        lines.push(
          `- 小于 13px 文本：${r.tinyFonts.slice(0, 6).map((t) => `「${t.text}」(${t.fontSize}px)`).join('、')}`
        );
      }
      if (r.hiddenHeadings.length > 0) {
        lines.push(`- 标题不可见（opacity: 0）：${r.hiddenHeadings.join('、')}`);
      }
      if (r.contrast.failures.length > 0) {
        lines.push('- 像素级对比度未达标项：');
        for (const f of r.contrast.failures) {
          lines.push(
            `  - 「${f.text}」(${f.fontSize}px/${f.fontWeight})：实测 \`${f.ratio}:1\` < 阈值 \`${f.threshold}:1\`（前景色 \`${f.fg}\`，采样背景 \`${f.bg}\`）`
          );
        }
      }
      lines.push('');
    }
  }

  return lines.join('\n') + '\n';
}

async function isReachable(url) {
  try {
    const res = await fetch(url, { signal: AbortSignal.timeout(2500) });
    return res.ok;
  } catch {
    return false;
  }
}

/** 为 deploy/portal/index.html 启动临时本地静态服务，无需外部依赖 */
function startPortalServer() {
  const html = fs.readFileSync(PORTAL_HTML, 'utf8');
  return new Promise((resolve) => {
    const server = http.createServer((req, res) => {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      res.end(html);
    });
    server.listen(0, '127.0.0.1', () => {
      const addr = server.address();
      resolve({ server, url: `http://127.0.0.1:${addr.port}/` });
    });
  });
}

async function runCli() {
  const outDir = process.env.QA_OUT_DIR || DEFAULT_OUT_DIR;
  fs.mkdirSync(outDir, { recursive: true });

  const targets = [];
  let portalServer = null;

  if (fs.existsSync(PORTAL_HTML)) {
    const started = await startPortalServer();
    portalServer = started.server;
    targets.push({
      name: '统一门户 (portal)',
      url: started.url,
      viewports: [
        { name: '1440×900', width: 1440, height: 900, dpr: 2 },
        { name: '1366×768 矮屏', width: 1366, height: 768, dpr: 2 },
        { name: '390×844 移动', width: 390, height: 844, dpr: 2, isMobile: true },
      ],
      reducedMotionCheck: true,
    });
  }

  if (await isReachable(`${ADMIN_URL}/login`)) {
    targets.push({
      name: '管理端登录页 (admin)',
      url: `${ADMIN_URL}/login`,
      viewports: [
        { name: '1440×900', width: 1440, height: 900, dpr: 2 },
        { name: '1366×768 矮屏', width: 1366, height: 768, dpr: 2 },
      ],
      reducedMotionCheck: true,
    });
  } else {
    console.log(`[SKIP] 管理端开发服务未运行 (${ADMIN_URL})，已跳过在线管理端审计。`);
  }

  if (await isReachable(`${MOBILE_URL}/login`)) {
    targets.push({
      name: '移动端登录页 (mobile)',
      url: `${MOBILE_URL}/login`,
      viewports: [{ name: '390×844 移动', width: 390, height: 844, dpr: 3, isMobile: true }],
      reducedMotionCheck: true,
    });
  } else {
    console.log(`[SKIP] 移动端开发服务未运行 (${MOBILE_URL})，已跳过在线移动端审计。`);
  }

  const launchOptions = { headless: true };
  if (process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH) {
    launchOptions.executablePath = process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH;
  }

  const browser = await chromium.launch(launchOptions);
  const results = [];

  try {
    for (const target of targets) {
      for (const vp of target.viewports) {
        const context = await browser.newContext({
          viewport: { width: vp.width, height: vp.height },
          deviceScaleFactor: vp.dpr || 2,
          isMobile: Boolean(vp.isMobile),
          locale: 'zh-CN',
        });
        const page = await context.newPage();
        await page.goto(target.url, { waitUntil: 'networkidle' });
        const report = await auditPage(page, `${target.name} · ${vp.name}`);
        results.push(report);
        console.log(
          `[${report.ok ? 'PASS' : 'WARN'}] ${report.label} | 溢出=${report.overflowX}px | <13px=${report.tinyFonts.length} | 对比度=${report.contrast.passed}/${report.contrast.checked} (最低 ${report.contrast.minRatio ?? '—'}:1)`
        );
        await context.close();
      }

      if (target.reducedMotionCheck) {
        const vp = target.viewports[0];
        const context = await browser.newContext({
          viewport: { width: vp.width, height: vp.height },
          deviceScaleFactor: vp.dpr || 2,
          reducedMotion: 'reduce',
          locale: 'zh-CN',
        });
        const page = await context.newPage();
        await page.goto(target.url, { waitUntil: 'networkidle' });
        const report = await auditPage(page, `${target.name} · 弱动效模式`, { checkContrast: false });
        results.push(report);
        console.log(
          `[${report.ok ? 'PASS' : 'WARN'}] ${report.label} | 溢出=${report.overflowX}px | 隐藏标题=${report.hiddenHeadings.length}`
        );
        await context.close();
      }
    }
  } finally {
    await browser.close();
    if (portalServer) portalServer.close();
  }

  const jsonPath = path.join(outDir, 'qa-report.json');
  const mdPath = path.join(outDir, 'QA-REPORT.md');
  fs.writeFileSync(jsonPath, JSON.stringify(results, null, 2), 'utf8');
  fs.writeFileSync(mdPath, renderQaMarkdown(results), 'utf8');

  console.log(`\nQA 报告已生成：\n- ${mdPath}\n- ${jsonPath}`);
}

const isMain = process.argv[1] && import.meta.url === pathToFileURL(path.resolve(process.argv[1])).href;
if (isMain) {
  runCli().catch((err) => {
    console.error('[QA AUDIT ERROR]', err);
    process.exit(1);
  });
}
