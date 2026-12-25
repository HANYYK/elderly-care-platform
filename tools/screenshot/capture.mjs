import fs from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright';
import { auditPage, renderQaMarkdown, waitFontsAndFrames } from './qa-audit.mjs';

const ENABLE_QA_AUDIT = process.env.QA_AUDIT === '1' || process.argv.includes('--qa');
const QA_RESULTS = [];

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT_DIR = path.resolve(__dirname, '..', '..');

const BACKEND_URL = process.env.BACKEND_URL || 'http://127.0.0.1:8080';
const ADMIN_URL = process.env.ADMIN_URL || 'http://127.0.0.1:5173';
const MOBILE_URL = process.env.MOBILE_URL || 'http://127.0.0.1:5174';
const PASSWORD = process.env.DEMO_PASSWORD || 'Yilin@2026';

function formatYmd(date) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}${pad(date.getMonth() + 1)}${pad(date.getDate())}`;
}

function formatDateTime(date) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

function getGitShortCommit() {
  try {
    return execFileSync('git', ['rev-parse', '--short', 'HEAD'], {
      cwd: ROOT_DIR,
      encoding: 'utf8',
    }).trim();
  } catch {
    return 'unknown';
  }
}

const NOW = new Date();
const SHOT_VERSION = (process.env.SHOT_VERSION || `v1-${formatYmd(NOW)}`).trim();
const BATCH_TAG = SHOT_VERSION.split('-')[0] || 'v1';
const OUTPUT_DIR = path.join(ROOT_DIR, 'docs', 'screenshots', SHOT_VERSION);

const SHOT_META = [
  { file: '01-login.png', name: '管理端登录页', account: '未登录', section: '第 5 章 5.1 节（登录与权限控制）', volatile: '否' },
  { file: '02-dashboard.png', name: '运营数据看板（4 图 + 社区对比）', account: 'admin', section: '第 5 章 5.5 节（业务运营看板）', volatile: '是' },
  { file: '03-elder-list.png', name: '老人档案列表', account: 'admin', section: '第 5 章 5.2 节（老人与家属管理）', volatile: '否' },
  { file: '04-elder-form.png', name: '老人档案新增弹窗', account: 'admin', section: '第 5 章 5.2 节（老人与家属管理）', volatile: '否' },
  { file: '05-service-item.png', name: '服务项目列表', account: 'admin', section: '第 5 章 5.3 节（服务与排班管理）', volatile: '否' },
  { file: '06-staff-list.png', name: '服务人员列表', account: 'admin', section: '第 5 章 5.3 节（服务与排班管理）', volatile: '否' },
  { file: '07-staff-skill.png', name: '服务人员技能分配弹窗', account: 'admin', section: '第 5 章 5.3 节（服务与排班管理）', volatile: '否' },
  { file: '08-schedule.png', name: '人员排班管理矩阵', account: 'admin', section: '第 5 章 5.3 节（服务与排班管理）', volatile: '否' },
  { file: '09-order-list.png', name: '服务订单列表（带状态筛选）', account: 'admin', section: '第 5 章 5.4 节（订单审核与派单）', volatile: '是' },
  { file: '10-order-detail.png', name: '服务订单详情抽屉（含派单与执行记录）', account: 'admin', section: '第 5 章 5.4 节（订单全链路追溯）', volatile: '否' },
  { file: '11-order-review.png', name: '社区订单审核弹窗', account: 'admin', section: '第 5 章 5.4 节（订单审核与派单）', volatile: '否' },
  { file: '12-dispatch-recommend.png', name: '智能辅助推荐派单抽屉（Top3 候选 + 命中原因）', account: 'admin', section: '第 5 章 5.4 节（智能推荐派单核心实现）', volatile: '否' },
  { file: '13-my-tasks.png', name: '服务人员待办服务页', account: 'staff01', section: '第 5 章 5.4 节（服务接单与履约执行）', volatile: '否' },
  { file: '14-emergency-list.png', name: '社区应急事件列表', account: 'staff01', section: '第 5 章 5.5 节（紧急事件处置）', volatile: '否' },
  { file: '15-emergency-handle.png', name: '应急事件结案处置弹窗', account: 'staff01', section: '第 5 章 5.5 节（紧急事件处置）', volatile: '否' },
  { file: '16-sys-log.png', name: '系统操作审计日志', account: 'admin', section: '第 5 章 5.1 节（系统管理与安全审计）', volatile: '否' },
  { file: '17-sys-role.png', name: '角色权限管理', account: 'admin', section: '第 5 章 5.1 节（RBAC 角色权限）', volatile: '否' },
  { file: '18-sys-user.png', name: '系统用户管理', account: 'admin', section: '第 5 章 5.1 节（系统用户与社区范围）', volatile: '否' },
  { file: '19-m-login.png', name: '移动端登录页', account: '未登录', section: '第 5 章 5.6 节（移动端适老化实现）', volatile: '否' },
  { file: '20-m-home-standard.png', name: '移动端首页（标准字号）', account: 'elder01', section: '第 5 章 5.6 节（适老化字体切换对比）', volatile: '是' },
  { file: '21-m-home-large.png', name: '移动端首页（长辈大字版）', account: 'elder01', section: '第 5 章 5.6 节（适老化字体切换对比）', volatile: '是' },
  { file: '22-m-services.png', name: '移动端服务分类浏览', account: 'family01', section: '第 5 章 5.6 节（移动端服务预约）', volatile: '否' },
  { file: '23-m-booking.png', name: '移动端服务预约下单', account: 'family01', section: '第 5 章 5.6 节（移动端服务预约）', volatile: '否' },
  { file: '24-m-order-list.png', name: '移动端我的订单列表', account: 'family01', section: '第 5 章 5.6 节（订单跟踪与确认）', volatile: '否' },
  { file: '25-m-order-detail.png', name: '移动端订单详情页', account: 'family01', section: '第 5 章 5.6 节（订单跟踪与确认）', volatile: '否' },
  { file: '26-m-evaluate.png', name: '移动端多维服务评价表单', account: 'family01', section: '第 5 章 5.6 节（服务确认与评价闭环）', volatile: '否' },
  { file: '27-m-emergency.png', name: '移动端紧急求助上报页', account: 'elder01', section: '第 5 章 5.5 节（一键紧急求助）', volatile: '否' },
  { file: '28-m-profile.png', name: '移动端个人中心', account: 'elder01', section: '第 5 章 5.6 节（用户资料与安全设置）', volatile: '是' },
  { file: '29-m-notification.png', name: '移动端站内消息通知列表', account: 'elder01', section: '第 5 章 5.5 节（站内消息提醒）', volatile: '否' },
];

async function apiRequest(method, apiPath, token = null, body = undefined) {
  const headers = { 'Content-Type': 'application/json' };
  if (token) headers.Authorization = `Bearer ${token}`;
  const res = await fetch(`${BACKEND_URL}/api/v1${apiPath}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch {
    throw new Error(`${method} ${apiPath} 返回非 JSON (HTTP ${res.status}): ${text.slice(0, 200)}`);
  }
  if (!res.ok || json.code !== 200) {
    throw new Error(`${method} ${apiPath} 失败 (HTTP ${res.status}, code=${json.code}): ${json.message || text}`);
  }
  return json.data;
}

async function apiLogin(username) {
  const data = await apiRequest('POST', '/auth/login', null, {
    username,
    password: PASSWORD,
  });
  return data.accessToken || data.token;
}

async function checkServicesReady() {
  const checks = [
    { name: 'admin-web', url: `${ADMIN_URL}/login` },
    { name: 'mobile-web', url: `${MOBILE_URL}/login` },
  ];
  for (const c of checks) {
    const res = await fetch(c.url);
    if (!res.ok) {
      throw new Error(`${c.name} (${c.url}) 不可用，HTTP ${res.status}`);
    }
  }
  const adminToken = await apiLogin('admin');
  if (!adminToken) {
    throw new Error(`后端 (${BACKEND_URL}) 登录未返回有效 Token`);
  }
  return adminToken;
}

async function ensureTop3RecommendCandidates(adminToken) {
  const orderPage = await apiRequest('GET', '/orders?keyword=ORD202612090001&pageNum=1&pageSize=5', adminToken);
  const order = (orderPage.records || []).find((o) => o.orderNo === 'ORD202612090001');
  if (!order) {
    throw new Error('未找到待派单演示样本 ORD202612090001，请确认已导入 init-data.sql');
  }

  let currentRecs = await apiRequest('GET', `/orders/${order.id}/recommend-staff`, adminToken);
  if (currentRecs.length >= 3) {
    return { order, count: currentRecs.length };
  }

  const skills = await apiRequest('GET', '/staff/skills', adminToken);
  const escortSkill = skills.find((s) => s.skillCode === 'SKILL_ESCORT');
  if (!escortSkill) {
    throw new Error('未找到 SKILL_ESCORT 技能字典');
  }

  const staffPage = await apiRequest('GET', '/staff?communityId=1&serviceStatus=ACTIVE&pageNum=1&pageSize=20', adminToken);
  const existingRecStaffIds = new Set(currentRecs.map((r) => r.staffId));
  const candidatesToPrep = (staffPage.records || []).filter((s) => !existingRecStaffIds.has(s.id));

  for (const staff of candidatesToPrep) {
    if (currentRecs.length >= 3) break;

    const detail = await apiRequest('GET', `/staff/${staff.id}`, adminToken);
    const currentSkills = (detail.skills || []).map((sk) => ({
      skillId: sk.skillId,
      certLevel: sk.certLevel || 'STANDARD',
    }));
    if (!currentSkills.some((sk) => sk.skillId === escortSkill.id)) {
      currentSkills.push({ skillId: escortSkill.id, certLevel: 'STANDARD' });
      await apiRequest('PUT', `/staff/${staff.id}/skills`, adminToken, { skills: currentSkills });
    }

    try {
      await apiRequest('POST', '/staff/schedules', adminToken, {
        staffId: staff.id,
        workDate: order.appointmentDate,
        shiftSlot: order.appointmentSlot,
        maxOrders: 3,
      });
    } catch (err) {
      // 若排班已存在则忽略冲突
      if (!String(err.message).includes('已存在') && !String(err.message).includes('冲突')) {
        throw err;
      }
    }

    currentRecs = await apiRequest('GET', `/orders/${order.id}/recommend-staff`, adminToken);
  }

  return { order, count: currentRecs.length };
}

async function waitAdminIdle(page) {
  await page.waitForLoadState('networkidle').catch(() => {});
  await page.waitForFunction(() => {
    const masks = Array.from(document.querySelectorAll('.el-loading-mask'));
    const hasVisibleMask = masks.some((el) => {
      const style = window.getComputedStyle(el);
      return style.display !== 'none' && style.visibility !== 'hidden' && Number(style.opacity) > 0;
    });
    const skeletons = Array.from(document.querySelectorAll('.el-skeleton'));
    const hasVisibleSkeleton = skeletons.some((el) => {
      const style = window.getComputedStyle(el);
      return style.display !== 'none' && style.visibility !== 'hidden';
    });
    return !hasVisibleMask && !hasVisibleSkeleton;
  }, { timeout: 20000 });
  await page.waitForTimeout(300);
}

async function waitMobileIdle(page) {
  await page.waitForLoadState('networkidle').catch(() => {});
  await page.waitForFunction(() => {
    const skeletons = Array.from(document.querySelectorAll('.van-skeleton'));
    return !skeletons.some((el) => window.getComputedStyle(el).display !== 'none');
  }, { timeout: 20000 });
  await page.waitForTimeout(350);
}

async function loginAdminUI(page, username) {
  await page.goto(`${ADMIN_URL}/login`, { waitUntil: 'networkidle' });
  await page.waitForSelector('input[placeholder="请输入登录账号"]', { timeout: 15000 });
  await page.fill('input[placeholder="请输入登录账号"]', username);
  await page.fill('input[placeholder="请输入密码"]', PASSWORD);
  await page.getByRole('button', { name: /登录管理后台/ }).click();
  await page.waitForURL((url) => !url.pathname.endsWith('/login'), { timeout: 20000 });
  await waitAdminIdle(page);
}

async function loginMobileUI(page, username) {
  await page.goto(`${MOBILE_URL}/login`, { waitUntil: 'networkidle' });
  await page.waitForSelector('input[placeholder="请输入您的账号"]', { timeout: 15000 });
  await page.fill('input[placeholder="请输入您的账号"]', username);
  await page.fill('input[placeholder="请输入密码"]', PASSWORD);
  await page.getByRole('button', { name: /立即登录/ }).click();
  await page.waitForURL((url) => !url.pathname.endsWith('/login'), { timeout: 20000 });
  await waitMobileIdle(page);
}

function readPngInfo(filePath) {
  const buf = fs.readFileSync(filePath);
  if (buf.length < 24 || buf.toString('hex', 0, 8) !== '89504e470d0a1a0a') {
    return { width: 0, height: 0, bytes: buf.length };
  }
  return {
    width: buf.readUInt32BE(16),
    height: buf.readUInt32BE(20),
    bytes: buf.length,
  };
}

async function saveShot(page, fileName, options = {}) {
  const fullPath = path.join(OUTPUT_DIR, fileName);
  await waitFontsAndFrames(page);
  await page.screenshot({ path: fullPath, ...options });
  const info = readPngInfo(fullPath);
  if (ENABLE_QA_AUDIT) {
    const qa = await auditPage(page, fileName);
    QA_RESULTS.push(qa);
    console.log(
      `[SHOT] ${fileName} (${info.width}x${info.height}, ${(info.bytes / 1024).toFixed(1)} KB) | QA=${qa.ok ? 'PASS' : 'WARN'} 溢出=${qa.overflowX}px 对比度=${qa.contrast.passed}/${qa.contrast.checked}`
    );
  } else {
    console.log(`[SHOT] ${fileName} (${info.width}x${info.height}, ${(info.bytes / 1024).toFixed(1)} KB)`);
  }
  return info;
}

function writeIndexMd(commitHash, accountOverrides, notes) {
  const lines = [
    `# 安颐云系统界面截图索引（批次 \`${SHOT_VERSION}\`）`,
    '',
    `- **截图日期**：\`${formatDateTime(NOW)}\``,
    `- **批次号**：\`${BATCH_TAG}\`（目录 \`docs/screenshots/${SHOT_VERSION}/\`）`,
    `- **Git 提交号**：\`${commitHash}\``,
    `- **运行端口**：后端 \`${BACKEND_URL}\`（\`dev\` profile）、管理端 \`${ADMIN_URL}\`、移动端 \`${MOBILE_URL}\``,
    `- **演示数据**：已导入 \`database/init-data.sql\` + \`database/demo-data.sql\``,
    `- **视口与倍率**：桌面端 \`1440×900 @2x\`（01–18），移动端 \`390×844 @3x\`（19–29）`,
    '',
    '| 文件名 | 页面名称 | 截图账号 | 建议放入论文第 5 章哪一节 | 本批是否可能过时 |',
    '|---|---|---|---|---|',
    ...SHOT_META.map((item) => {
      const acct = accountOverrides[item.file] || item.account;
      return `| \`${item.file}\` | ${item.name} | \`${acct}\` | ${item.section} | ${item.volatile} |`;
    }),
    '',
  ];

  if (notes.length > 0) {
    lines.push('## 采集说明与备注', '');
    for (const note of notes) {
      lines.push(`- ${note}`);
    }
    lines.push('');
  }

  fs.writeFileSync(path.join(OUTPUT_DIR, 'INDEX.md'), lines.join('\n'), 'utf8');
}

async function main() {
  // 1. 严禁覆盖已有批次目录
  if (fs.existsSync(OUTPUT_DIR) && fs.readdirSync(OUTPUT_DIR).length > 0) {
    throw new Error(
      `目标输出目录已存在且非空：${OUTPUT_DIR}。请通过环境变量 SHOT_VERSION 指定新批次目录，切勿覆盖已有批次。`
    );
  }
  fs.mkdirSync(OUTPUT_DIR, { recursive: true });

  // 2. 前置健康检查
  const adminToken = await checkServicesReady();
  const commitHash = getGitShortCommit();
  const accountOverrides = {};
  const notes = [
    '全部页面均基于虚拟演示数据（init-data.sql + demo-data.sql），不含任何真实个人信息。',
    '27-m-emergency.png 截取移动端 /emergency 紧急求助上报表单页；首页 92px 红色大按钮触控区已在 20-m-home-standard.png 与 21-m-home-large.png 中完整展示。',
  ];

  const launchOptions = { headless: true };
  if (process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH) {
    launchOptions.executablePath = process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH;
  }
  const browser = await chromium.launch(launchOptions);

  try {
    // =========================================================================
    // 第一部分：管理端（Desktop 1440x900 @2x）—— 01 至 18
    // =========================================================================
    const adminContext = await browser.newContext({
      viewport: { width: 1440, height: 900 },
      deviceScaleFactor: 2,
      locale: 'zh-CN',
    });
    const adminPage = await adminContext.newPage();

    // 01 login
    await adminPage.goto(`${ADMIN_URL}/login`, { waitUntil: 'networkidle' });
    await adminPage.waitForSelector('.form-heading', { timeout: 15000 });
    await adminPage.waitForTimeout(300);
    await saveShot(adminPage, '01-login.png');

    // 登录 admin
    await loginAdminUI(adminPage, 'admin');

    // 02 dashboard（等待 4 张 ECharts 图 + 社区对比表完全渲染，额外等待 1000ms）
    // 任务 31 将 .admin-shell/.admin-workspace 固定为 100vh + overflow:hidden；
    // 全页截图瞬间临时放开容器高度以保留完整 4 图 + 社区对比 + 待办预览，截完立即恢复
    await adminPage.goto(`${ADMIN_URL}/dashboard`, { waitUntil: 'networkidle' });
    await waitAdminIdle(adminPage);
    await adminPage.waitForFunction(() => {
      const canvases = Array.from(document.querySelectorAll('.chart-box canvas'));
      return canvases.length >= 4 && canvases.every((c) => c.width > 0 && c.height > 0);
    }, { timeout: 25000 });
    await adminPage.waitForTimeout(1000);
    await adminPage.evaluate(() => {
      const shell = document.querySelector('.admin-shell');
      const ws = document.querySelector('.admin-workspace');
      const main = document.querySelector('.admin-main');
      if (shell) { shell.style.height = 'auto'; shell.style.overflow = 'visible'; }
      if (ws) { ws.style.height = 'auto'; ws.style.overflow = 'visible'; }
      if (main) { main.style.overflow = 'visible'; }
    });
    await adminPage.waitForTimeout(250);
    await saveShot(adminPage, '02-dashboard.png', { fullPage: true });
    await adminPage.evaluate(() => {
      const shell = document.querySelector('.admin-shell');
      const ws = document.querySelector('.admin-workspace');
      const main = document.querySelector('.admin-main');
      if (shell) { shell.style.height = ''; shell.style.overflow = ''; }
      if (ws) { ws.style.height = ''; ws.style.overflow = ''; }
      if (main) { main.style.overflow = ''; }
    });

    // 03 elder-list
    await adminPage.goto(`${ADMIN_URL}/elders`, { waitUntil: 'networkidle' });
    await waitAdminIdle(adminPage);
    await adminPage.waitForSelector('.el-table__body tr', { timeout: 15000 });
    await saveShot(adminPage, '03-elder-list.png');

    // 04 elder-form
    await adminPage.getByRole('button', { name: /新增档案/ }).click();
    await adminPage.waitForSelector('.el-dialog', { state: 'visible', timeout: 10000 });
    await adminPage.waitForTimeout(350);
    await saveShot(adminPage, '04-elder-form.png');
    await adminPage.keyboard.press('Escape');
    await adminPage.waitForTimeout(200);

    // 05 service-item
    await adminPage.goto(`${ADMIN_URL}/services`, { waitUntil: 'networkidle' });
    await waitAdminIdle(adminPage);
    await adminPage.waitForSelector('.el-table__body tr', { timeout: 15000 });
    await saveShot(adminPage, '05-service-item.png');

    // 06 staff-list
    await adminPage.goto(`${ADMIN_URL}/staff`, { waitUntil: 'networkidle' });
    await waitAdminIdle(adminPage);
    await adminPage.waitForSelector('.el-table__body tr', { timeout: 15000 });
    await saveShot(adminPage, '06-staff-list.png');

    // 07 staff-skill
    await adminPage.getByRole('button', { name: /分配技能/ }).first().click();
    await adminPage.waitForSelector('.el-dialog', { state: 'visible', timeout: 10000 });
    await adminPage.waitForTimeout(350);
    await saveShot(adminPage, '07-staff-skill.png');
    await adminPage.keyboard.press('Escape');
    await adminPage.waitForTimeout(200);

    // 08 schedule
    await adminPage.goto(`${ADMIN_URL}/staff/schedules`, { waitUntil: 'networkidle' });
    await waitAdminIdle(adminPage);
    await adminPage.waitForSelector('.matrix-card', { timeout: 15000 });
    await adminPage.waitForTimeout(400);
    await saveShot(adminPage, '08-schedule.png');

    // 09 order-list（带状态筛选：已评价）
    await adminPage.goto(`${ADMIN_URL}/orders?orderStatus=EVALUATED`, { waitUntil: 'networkidle' });
    await waitAdminIdle(adminPage);
    await adminPage.waitForSelector('.el-table__body tr', { timeout: 15000 });
    await saveShot(adminPage, '09-order-list.png');

    // 10 order-detail（搜索 ORD202612070001，展示完整派单+执行+评价记录）
    await adminPage.goto(`${ADMIN_URL}/orders`, { waitUntil: 'networkidle' });
    await waitAdminIdle(adminPage);
    await adminPage.fill('input[placeholder="搜索订单号或老人姓名"]', 'ORD202612070001');
    await adminPage.getByRole('button', { name: /^查询$/ }).click();
    await waitAdminIdle(adminPage);
    await adminPage.waitForSelector('.el-table__body tr:has-text("ORD202612070001")', { timeout: 15000 });
    await adminPage.locator('.el-table__body tr:has-text("ORD202612070001")').getByRole('button', { name: /详情/ }).click();
    await adminPage.waitForSelector('.el-drawer .disp-record-card', { state: 'visible', timeout: 15000 });
    await waitAdminIdle(adminPage);
    await adminPage.waitForTimeout(400);
    await saveShot(adminPage, '10-order-detail.png');
    await adminPage.keyboard.press('Escape');
    await adminPage.waitForTimeout(200);

    // 11 order-review（待审核订单审核弹窗）
    await adminPage.goto(`${ADMIN_URL}/orders?orderStatus=PENDING_REVIEW`, { waitUntil: 'networkidle' });
    await waitAdminIdle(adminPage);
    await adminPage.waitForSelector('.el-table__body tr', { timeout: 15000 });
    await adminPage.getByRole('button', { name: /审核/ }).first().click();
    await adminPage.waitForSelector('.el-dialog', { state: 'visible', timeout: 10000 });
    await adminPage.waitForTimeout(350);
    await saveShot(adminPage, '11-order-review.png');
    await adminPage.keyboard.press('Escape');
    await adminPage.waitForTimeout(200);

    // 12 dispatch-recommend（最重要：确保 ORD202612090001 返回真实 Top3 候选卡片 + 命中原因）
    const top3Info = await ensureTop3RecommendCandidates(adminToken);
    notes.push(
      `12-dispatch-recommend.png 针对 ORD202612090001 实时调用 100 分制推荐接口，共展示 ${top3Info.count} 位候选人及命中原因（通过已有管理端 API 为演示库补充同社区技能与排班，未改动 SQL/业务代码）。`
    );
    await adminPage.goto(`${ADMIN_URL}/orders`, { waitUntil: 'networkidle' });
    await waitAdminIdle(adminPage);
    await adminPage.fill('input[placeholder="搜索订单号或老人姓名"]', 'ORD202612090001');
    await adminPage.getByRole('button', { name: /^查询$/ }).click();
    await waitAdminIdle(adminPage);
    await adminPage.waitForSelector('.el-table__body tr:has-text("ORD202612090001")', { timeout: 15000 });
    await adminPage.locator('.el-table__body tr:has-text("ORD202612090001")').getByRole('button', { name: /推荐派单/ }).click();
    await adminPage.waitForSelector('.el-drawer .reason-pill', { state: 'visible', timeout: 15000 });
    await waitAdminIdle(adminPage);
    await adminPage.waitForTimeout(450);
    await saveShot(adminPage, '12-dispatch-recommend.png');
    await adminPage.keyboard.press('Escape');
    await adminPage.waitForTimeout(200);

    // 16 sys-log / 17 sys-role / 18 sys-user（趁 admin 会话直接截完，再切 staff01）
    await adminPage.goto(`${ADMIN_URL}/system/logs`, { waitUntil: 'networkidle' });
    await waitAdminIdle(adminPage);
    await adminPage.waitForSelector('.el-table__body tr', { timeout: 15000 });
    await saveShot(adminPage, '16-sys-log.png');

    await adminPage.goto(`${ADMIN_URL}/system/roles`, { waitUntil: 'networkidle' });
    await waitAdminIdle(adminPage);
    await adminPage.waitForSelector('.el-table__body tr', { timeout: 15000 });
    await saveShot(adminPage, '17-sys-role.png');

    await adminPage.goto(`${ADMIN_URL}/system/users`, { waitUntil: 'networkidle' });
    await waitAdminIdle(adminPage);
    await adminPage.waitForSelector('.el-table__body tr', { timeout: 15000 });
    await saveShot(adminPage, '18-sys-user.png');

    await adminContext.close();

    // =========================================================================
    // 管理端 staff01 账号 —— 13、14、15
    // =========================================================================
    const staffContext = await browser.newContext({
      viewport: { width: 1440, height: 900 },
      deviceScaleFactor: 2,
      locale: 'zh-CN',
    });
    const staffPage = await staffContext.newPage();
    await loginAdminUI(staffPage, 'staff01');

    // 13 my-tasks
    await staffPage.goto(`${ADMIN_URL}/my-tasks`, { waitUntil: 'networkidle' });
    await waitAdminIdle(staffPage);
    await staffPage.waitForSelector('.el-table__body tr', { timeout: 15000 });
    await saveShot(staffPage, '13-my-tasks.png');

    // 14 emergency-list
    await staffPage.goto(`${ADMIN_URL}/emergencies`, { waitUntil: 'networkidle' });
    await waitAdminIdle(staffPage);
    await staffPage.waitForSelector('.el-table__body tr', { timeout: 15000 });
    await saveShot(staffPage, '14-emergency-list.png');

    // 15 emergency-handle（对 EMG202612080001 受理后打开结案归档处置弹窗）
    const emgRow = staffPage.locator('.el-table__body tr:has-text("EMG202612080001")').first();
    const acceptBtn = emgRow.getByRole('button', { name: /受理/ });
    if ((await acceptBtn.count()) > 0) {
      await acceptBtn.click();
      await staffPage.waitForSelector('.el-message-box__btns .el-button--primary', { state: 'visible', timeout: 10000 });
      await staffPage.locator('.el-message-box__btns .el-button--primary').click();
      await waitAdminIdle(staffPage);
      await staffPage.waitForTimeout(3200);
    }
    await emgRow.getByRole('button', { name: /结案/ }).click();
    await staffPage.waitForSelector('.el-dialog:has-text("紧急事件结案归档")', { state: 'visible', timeout: 10000 });
    await staffPage.waitForTimeout(350);
    await saveShot(staffPage, '15-emergency-handle.png');

    await staffContext.close();

    // =========================================================================
    // 第二部分：移动端（Mobile 390x844 @3x）—— 19 至 29
    // =========================================================================
    const elderContext = await browser.newContext({
      viewport: { width: 390, height: 844 },
      deviceScaleFactor: 3,
      isMobile: true,
      hasTouch: true,
      locale: 'zh-CN',
    });
    const elderPage = await elderContext.newPage();

    // 19 m-login
    await elderPage.goto(`${MOBILE_URL}/login`, { waitUntil: 'networkidle' });
    await elderPage.waitForSelector('.card-heading', { timeout: 15000 });
    await elderPage.waitForTimeout(300);
    await saveShot(elderPage, '19-m-login.png');

    // 登录 elder01
    await loginMobileUI(elderPage, 'elder01');

    // 20 m-home-standard
    await elderPage.goto(`${MOBILE_URL}/home`, { waitUntil: 'networkidle' });
    await waitMobileIdle(elderPage);
    await elderPage.evaluate(() => localStorage.setItem('yilin_mobile_large_text', '0'));
    await elderPage.reload({ waitUntil: 'networkidle' });
    await waitMobileIdle(elderPage);
    await elderPage.waitForSelector('.service-item-card', { timeout: 15000 });
    await saveShot(elderPage, '20-m-home-standard.png');

    // 21 m-home-large（点击大字版按钮，等待提示 Toast 自动消退后截取，与 20 成对对比）
    await elderPage.locator('.font-toggle-btn').click();
    await elderPage.waitForSelector('.mobile-viewport-frame.is-large-text', { timeout: 10000 });
    await elderPage.waitForTimeout(2400);
    await saveShot(elderPage, '21-m-home-large.png');

    // 切回标准字号，继续截取 27、28、29
    await elderPage.locator('.font-toggle-btn').click();
    await elderPage.waitForTimeout(2200);

    // 27 m-emergency
    await elderPage.goto(`${MOBILE_URL}/emergency`, { waitUntil: 'networkidle' });
    await waitMobileIdle(elderPage);
    await elderPage.waitForSelector('.type-grid', { timeout: 15000 });
    await saveShot(elderPage, '27-m-emergency.png');

    // 28 m-profile
    await elderPage.goto(`${MOBILE_URL}/profile`, { waitUntil: 'networkidle' });
    await waitMobileIdle(elderPage);
    await elderPage.waitForTimeout(300);
    await saveShot(elderPage, '28-m-profile.png');

    // 29 m-notification（先检查 elder01 是否有站内通知；若无则改用拥有真实预置通知的 family01 并在 INDEX.md 透明标注）
    const elderToken = await apiLogin('elder01');
    const elderNotify = await apiRequest('GET', '/notifications?pageNum=1&pageSize=10', elderToken);
    let capturedNotifyWithElder = false;
    if ((elderNotify.records || []).length > 0) {
      await elderPage.goto(`${MOBILE_URL}/notifications`, { waitUntil: 'networkidle' });
      await waitMobileIdle(elderPage);
      await elderPage.waitForSelector('.msg-card', { timeout: 15000 });
      await saveShot(elderPage, '29-m-notification.png');
      capturedNotifyWithElder = true;
    }

    await elderContext.close();

    // =========================================================================
    // 移动端 family01 账号 —— 22、23、24、25、26（以及兜底 29）
    // =========================================================================
    const familyContext = await browser.newContext({
      viewport: { width: 390, height: 844 },
      deviceScaleFactor: 3,
      isMobile: true,
      hasTouch: true,
      locale: 'zh-CN',
    });
    const familyPage = await familyContext.newPage();
    await loginMobileUI(familyPage, 'family01');

    // 22 m-services
    await familyPage.goto(`${MOBILE_URL}/services`, { waitUntil: 'networkidle' });
    await waitMobileIdle(familyPage);
    await familyPage.waitForSelector('.service-card', { timeout: 15000 });
    await saveShot(familyPage, '22-m-services.png');

    // 23 m-booking（fullPage 保证老人选择与时段快捷按钮均完整呈现）
    await familyPage.goto(`${MOBILE_URL}/booking`, { waitUntil: 'networkidle' });
    await waitMobileIdle(familyPage);
    await familyPage.waitForSelector('.slot-grid', { timeout: 15000 });
    await saveShot(familyPage, '23-m-booking.png', { fullPage: true });

    // 24 m-order-list
    await familyPage.goto(`${MOBILE_URL}/orders`, { waitUntil: 'networkidle' });
    await waitMobileIdle(familyPage);
    await familyPage.waitForSelector('.order-card', { timeout: 15000 });
    await saveShot(familyPage, '24-m-order-list.png');

    // 25 m-order-detail（ORD202612070001，id=1，含完整评价展示）
    await familyPage.goto(`${MOBILE_URL}/orders/1`, { waitUntil: 'networkidle' });
    await waitMobileIdle(familyPage);
    await familyPage.waitForSelector('.status-banner', { timeout: 15000 });
    await saveShot(familyPage, '25-m-order-detail.png');

    // 26 m-evaluate（查找 family01 名下 COMPLETED 状态的演示订单，滚动至评价卡片）
    const familyToken = await apiLogin('family01');
    const completedPage = await apiRequest('GET', '/orders?orderStatus=COMPLETED&pageNum=1&pageSize=10', familyToken);
    const completedOrder = (completedPage.records || [])[0];
    if (!completedOrder) {
      throw new Error('未找到 family01 的 COMPLETED 订单，无法截取 26-m-evaluate.png');
    }
    await familyPage.goto(`${MOBILE_URL}/orders/${completedOrder.id}`, { waitUntil: 'networkidle' });
    await waitMobileIdle(familyPage);
    await familyPage.waitForSelector('.eval-card .van-rate', { timeout: 15000 });
    await familyPage.locator('.eval-card').scrollIntoViewIfNeeded();
    await familyPage.waitForTimeout(350);
    await saveShot(familyPage, '26-m-evaluate.png');

    // 29 m-notification 兜底（init-data.sql 中 family01 预置有“服务完工确认通知”）
    if (!capturedNotifyWithElder) {
      await familyPage.goto(`${MOBILE_URL}/notifications`, { waitUntil: 'networkidle' });
      await waitMobileIdle(familyPage);
      await familyPage.waitForSelector('.msg-card', { timeout: 15000 });
      await saveShot(familyPage, '29-m-notification.png');
      accountOverrides['29-m-notification.png'] = 'family01';
      notes.push(
        '29-m-notification.png：因 init-data.sql 中预置通知归属 family01/staff01/worker01，elder01 初始列表为空，故采用 family01 账号截取真实站内通知列表并在上表如实标注。'
      );
    }

    await familyContext.close();
  } finally {
    await browser.close();
  }

  // 3. 写出索引文档 INDEX.md（若开启 QA 审计则同步写出 QA-REPORT.md 与 qa-report.json）
  writeIndexMd(commitHash, accountOverrides, notes);
  if (ENABLE_QA_AUDIT && QA_RESULTS.length > 0) {
    fs.writeFileSync(
      path.join(OUTPUT_DIR, 'QA-REPORT.md'),
      renderQaMarkdown(QA_RESULTS, `安颐云全量截图像素级视觉 QA 报告（${SHOT_VERSION}）`),
      'utf8'
    );
    fs.writeFileSync(
      path.join(OUTPUT_DIR, 'qa-report.json'),
      JSON.stringify(QA_RESULTS, null, 2),
      'utf8'
    );
    console.log(`[QA] 视觉审计报告已写入 ${path.join(OUTPUT_DIR, 'QA-REPORT.md')}`);
  }
  const pngCount = fs.readdirSync(OUTPUT_DIR).filter((f) => f.endsWith('.png')).length;
  console.log(`\nCapture finished: ${pngCount}/${SHOT_META.length} screenshots saved to ${OUTPUT_DIR}`);
}

main().catch((err) => {
  console.error('[CAPTURE ERROR]', err);
  process.exit(1);
});
