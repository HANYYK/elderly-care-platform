import { chromium, webkit } from 'playwright';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import { fileURLToPath } from 'node:url';

const distDir = fileURLToPath(new URL('../../frontend/mobile-web/dist/', import.meta.url));
const portalHtmlPath = fileURLToPath(new URL('../../deploy/portal/index.html', import.meta.url));

const SERVICE_ITEMS = [
  { id: 1, itemName: '社区营养助餐', category: 'MEAL', price: 18, durationMinutes: 60, subsidyEligible: 1, communityId: 1, description: '少盐清淡热餐配送' },
  { id: 2, itemName: '居家适老保洁护理', category: 'CLEANING', price: 80, durationMinutes: 120, subsidyEligible: 1, communityId: 1, description: '全屋适老深度保洁' },
  { id: 3, itemName: '专业助浴护理', category: 'BATH', price: 120, durationMinutes: 90, subsidyEligible: 0, communityId: 1, description: '安全助浴协助' },
  { id: 4, itemName: '医院陪同就医', category: 'ESCORT', price: 150, durationMinutes: 180, subsidyEligible: 0, communityId: 1, description: '全程陪同挂号取药' },
];

const COMMUNITIES = [
  { id: 1, communityName: '阳光社区', contactName: '王站长', contactPhone: '0510-88886666', address: '阳光路 18 号' },
];

async function verifyPortal(browser, engineName) {
  const html = fs.readFileSync(portalHtmlPath, 'utf8');
  assert.ok(html.includes('target="_blank"'), 'portal/index.html must open role links in a new tab');
  assert.ok(html.includes('viewport-fit=cover'), 'portal/index.html must include viewport-fit=cover');

  const page = await browser.newPage({ hasTouch: true, isMobile: true, viewport: { width: 390, height: 844 } });
  try {
    await page.setContent(html, { waitUntil: 'load' });
    for (const [width, height] of [[320, 568], [390, 844]]) {
      await page.setViewportSize({ width, height });
      const metrics = await page.evaluate(() => {
        const links = Array.from(document.querySelectorAll('.port-link'));
        const minHeight = Math.min(...links.map((el) => el.getBoundingClientRect().height));
        const allBlankSafe = links.every(
          (el) => el.getAttribute('target') === '_blank' && (el.getAttribute('rel') || '').includes('noopener'),
        );
        return {
          overflow: document.documentElement.scrollWidth > innerWidth,
          minHeight,
          allBlankSafe,
          count: links.length,
        };
      });
      assert.equal(metrics.count, 5);
      assert.equal(metrics.allBlankSafe, true);
      assert.equal(metrics.overflow, false, `${engineName} portal overflow at ${width}x${height}`);
      assert.ok(metrics.minHeight >= 48, `${engineName} portal tap target too small: ${metrics.minHeight}`);
    }
  } finally {
    await page.close();
  }
}

async function createMockedPage(browser, role, opts = {}) {
  const page = await browser.newPage({
    hasTouch: true,
    isMobile: true,
    viewport: { width: 390, height: 844 },
  });
  page.setDefaultTimeout(10000);
  const errors = [];
  const apiCalls = [];
  page.on('pageerror', (e) => errors.push(e.message));

  await page.addInitScript(() => {
    window.__uploadedFiles = [];
    const origAppend = FormData.prototype.append;
    FormData.prototype.append = function (name, value, filename) {
      if (value instanceof Blob) {
        window.__uploadedFiles.push({
          field: String(name),
          name: value instanceof File ? value.name : String(filename || ''),
          type: value.type,
          size: value.size,
          blob: value,
        });
      }
      return origAppend.apply(this, arguments);
    };
  });

  if (opts.authed !== false) {
    await page.addInitScript(() => localStorage.setItem('yilin_mobile_token', 'test-token'));
  }

  const origin = `https://${role}.truse.cn`;
  let uploadedFileMeta = null;

  await page.route('**/*', async (route) => {
    const req = route.request();
    const url = new URL(req.url());
    if (url.origin !== origin) return route.abort();
    const path = url.pathname;

    if (path.startsWith('/mobile/')) {
      const filePart = path.slice(8);
      const target = distDir + (filePart.includes('.') ? filePart : 'index.html');
      return route.fulfill({ path: target });
    }

    apiCalls.push({ method: req.method(), path });

    if (path.endsWith('/auth/me')) {
      return route.fulfill({
        json: {
          code: 200,
          data: {
            id: role === 'worker' ? 3 : role === 'family' ? 2 : 1,
            username: `${role}01`,
            realName: role === 'worker' ? '李护理' : role === 'family' ? '周家属' : '周长青',
            phone: '13800138000',
            communityId: 1,
            communityName: '阳光社区',
            roles: [role.toUpperCase()],
            permissions: [],
          },
        },
      });
    }

    if (path.endsWith('/auth/community-contacts') || path.endsWith('/communities')) {
      return route.fulfill({ json: { code: 200, data: COMMUNITIES } });
    }

    if (path.endsWith('/service-items')) {
      return route.fulfill({ json: { code: 200, data: SERVICE_ITEMS } });
    }

    if (path.endsWith('/elders')) {
      return route.fulfill({
        json: {
          code: 200,
          data: {
            records: [
              { id: 1, elderCode: 'ELD20260001', name: '周长青', phone: '13800138001', address: '阳光花园1号楼101室', communityId: 1, communityName: '阳光社区' },
            ],
            total: 1,
          },
        },
      });
    }

    if (path.endsWith('/family-relations/mine')) {
      return route.fulfill({
        json: {
          code: 200,
          data: [
            { id: 10, elderId: 1, elderCode: 'ELD20260001', elderName: '周长青', relationType: 'SON', bindStatus: 'APPROVED', isPrimary: 1, communityName: '阳光社区' },
          ],
        },
      });
    }

    if (path.endsWith('/orders/101') && req.method() === 'GET') {
      return route.fulfill({
        json: {
          code: 200,
          data: {
            id: 101,
            orderNo: 'ORD202612220101',
            orderStatus: role === 'worker' ? 'ACCEPTED' : 'PENDING_CONFIRM',
            serviceItemId: 2,
            serviceItemName: '居家适老保洁护理',
            serviceItemCategory: 'CLEANING',
            categorySnapshot: 'CLEANING',
            totalAmount: 80,
            appointmentDate: '2026-12-23',
            appointmentSlot: 'MORNING',
            elderId: 1,
            elderName: '周长青',
            communityName: '阳光社区',
            contactPhone: '13800138001',
            serviceAddress: '阳光花园1号楼101室',
            departTime: '2026-12-23T08:15:00',
            serviceDetails: JSON.stringify({ areas: '客厅', supplies: '家中提供', tasks: '地面清洁、厨房清洁' }),
          },
        },
      });
    }

    if (path.endsWith('/orders/101/execution')) {
      return route.fulfill({
        json: {
          code: 200,
          data: role === 'worker'
            ? null
            : {
                id: 1,
                orderId: 101,
                staffName: '李护理',
                execStatus: 'SUBMITTED',
                checkInTime: '2026-12-23T08:30:00',
                checkOutTime: '2026-12-23T10:00:00',
                serviceSummary: '已完成客厅与厨房适老保洁',
                taskResults: JSON.stringify(['地面清洁', '厨房清洁']),
              },
        },
      });
    }

    if (path.endsWith('/orders/101/evaluation')) {
      return route.fulfill({ json: { code: 200, data: null } });
    }

    if (path.endsWith('/orders/101/confirm') && req.method() === 'POST') {
      return route.fulfill({ json: { code: 200, data: null } });
    }

    if (path.endsWith('/emergencies') && req.method() === 'POST') {
      return route.fulfill({
        json: {
          code: 200,
          data: {
            id: 501,
            eventNo: 'EM202612220501',
            elderId: 1,
            elderName: '周长青',
            eventType: 'FALL',
            eventTypeLabel: '跌倒求助',
            severityLevel: 'HIGH',
            locationText: '阳光花园1号楼101室客厅',
            eventStatus: 'REPORTED',
            communityNotified: 2,
          },
        },
      });
    }

    if (path.endsWith('/emergencies/mine')) {
      return route.fulfill({ json: { code: 200, data: [] } });
    }

    if (path.endsWith('/files/upload') && req.method() === 'POST') {
      const buf = req.postDataBuffer() || Buffer.alloc(0);
      const raw = buf.toString('latin1');
      const filenameMatch = raw.match(/filename="([^"]+)"/);
      const contentTypeMatch = raw.match(/Content-Type:\s*([^\r\n]+)/i);
      const jpegSigIdx = buf.indexOf(Buffer.from([0xff, 0xd8, 0xff]));
      uploadedFileMeta = {
        size: buf.length,
        filename: filenameMatch?.[1] || '',
        contentType: contentTypeMatch?.[1]?.trim() || '',
        hasJpegMagic: jpegSigIdx >= 0,
      };
      return route.fulfill({ json: { code: 200, data: { fileKey: '0123456789abcdef0123456789abcdef' } } });
    }

    if (path.includes('unread')) {
      return route.fulfill({ json: { code: 200, data: 2 } });
    }

    if (path.endsWith('/orders/family-summary')) {
      return route.fulfill({
        json: {
          code: 200,
          data: [{ elderId: 1, activeCount: 1, confirmCount: 1, completedCount: 2, lastActivity: '2026-12-22T10:00:00' }],
        },
      });
    }

    return route.fulfill({ json: { code: 200, data: { records: [], total: 0 } } });
  });

  return { page, origin, errors, apiCalls, getUploadedFileMeta: () => uploadedFileMeta };
}

async function verifyLoginAndDialogs(browser, engineName) {
  const { page, origin, errors } = await createMockedPage(browser, 'elder', { authed: false });
  try {
    await page.goto(`${origin}/mobile/login`);
    const metaCheck = await page.evaluate(() => {
      const fd = document.querySelector('meta[name="format-detection"]')?.getAttribute('content') || '';
      const inputSize = parseFloat(getComputedStyle(document.querySelector('#mobile-username')).fontSize);
      return { fd, inputSize };
    });
    assert.ok(metaCheck.fd.includes('telephone=no'), `${engineName} missing format-detection telephone=no`);
    assert.ok(metaCheck.inputSize >= 16, `${engineName} input fontSize < 16px: ${metaCheck.inputSize}`);

    // 账号框按 Enter 聚焦密码框而不误提交
    await page.locator('#mobile-username').focus();
    await page.keyboard.press('Enter');
    const focusedId = await page.evaluate(() => document.activeElement?.id);
    assert.equal(focusedId, 'mobile-password', `${engineName} Enter on username should focus password`);

    // 联系社区弹窗挂载在 body 且点击「我知道了」可正常关闭
    await page.getByText('忘记密码？联系社区').tap();
    const dialog = page.locator('.van-dialog:visible');
    await dialog.waitFor();
    await dialog.locator('a[href^="tel:"]').first().waitFor();
    const dialogState = await page.evaluate(() => {
      const el = document.querySelector('.van-dialog');
      const tel = el?.querySelector('a[href^="tel:"]');
      return { inBody: el?.parentElement === document.body, hasTel: Boolean(tel) };
    });
    assert.equal(dialogState.inBody, true, `${engineName} LoginView dialog must teleport to body`);
    assert.equal(dialogState.hasTel, true, `${engineName} LoginView dialog should have tel link`);

    await page.locator('.van-dialog:visible .van-dialog__confirm').tap();
    await dialog.waitFor({ state: 'hidden' });
    assert.deepEqual(errors, [], `${engineName} LoginView pageerror`);
  } finally {
    await page.close();
  }
}

async function verifyElderFlows(browser, engineName) {
  const { page, origin, errors, apiCalls } = await createMockedPage(browser, 'elder');
  try {
    // 1. 首页社区电话弹窗（可拨号 + 可关闭）
    await page.goto(`${origin}/mobile/home`);
    await page.getByText('查看社区电话').tap();
    const homeDialog = page.locator('.van-dialog:visible');
    await homeDialog.waitFor();
    assert.ok((await homeDialog.locator('a[href^="tel:"]').count()) >= 3, `${engineName} HomeView dial dialog missing tel links`);
    await homeDialog.locator('.van-dialog__confirm').tap();
    await homeDialog.waitFor({ state: 'hidden' });

    // 2. 预约页四类服务需求（无原生 select、单选胶囊、时间滚轮、日历弹窗）
    for (const [itemId, label] of [[2, '清洁区域'], [3, '行动能力'], [4, '就诊医院'], [1, '配送餐次']]) {
      await page.goto(`${origin}/mobile/booking?serviceItemId=${itemId}`);
      await page.locator('.specialist').waitFor();
      const specCheck = await page.evaluate(() => ({
        selectCount: document.querySelectorAll('.specialist select').length,
        timeInputCount: document.querySelectorAll('.specialist input[type="time"]').length,
        textInputs: document.querySelectorAll('.specialist input[type="text"]').length,
      }));
      assert.equal(specCheck.selectCount, 0, `${engineName} item ${itemId} should not use native <select>`);
      assert.equal(specCheck.timeInputCount, 0, `${engineName} item ${itemId} should not use native input[type=time]`);
      assert.ok(specCheck.textInputs >= 1, `${engineName} item ${itemId} missing text input`);
      const text = await page.locator('.specialist').innerText();
      assert.ok(text.includes(label), `${engineName} item ${itemId} missing ${label}`);
    }

    // 陪同就医时间选择弹窗 + 日历弹窗（均 teleport 至 body 且可确认关闭）
    await page.goto(`${origin}/mobile/booking?serviceItemId=4`);
    await page.locator('.spec-time-trigger').tap();
    await page.locator('.van-picker__confirm').waitFor();
    const pickerInBody = await page.evaluate(() => {
      const popup = document.querySelector('.van-popup:has(.van-picker)');
      return popup?.parentElement === document.body;
    });
    assert.equal(pickerInBody, true, `${engineName} time picker popup must teleport to body`);
    await page.locator('.van-picker__confirm').tap();
    await page.locator('.van-picker__confirm').waitFor({ state: 'hidden' });
    const chosenTime = await page.locator('.spec-time-trigger').innerText();
    assert.match(chosenTime, /\d{2}:\d{2}/, `${engineName} time picker should populate HH:mm`);

    await page.getByText('其他日期').tap();
    const calConfirm = page.locator('.van-calendar__confirm:visible');
    await calConfirm.waitFor();
    await calConfirm.tap();
    await calConfirm.waitFor({ state: 'hidden' });

    // 多视口零横向溢出检查
    for (const [width, height] of [[320, 530], [375, 667], [390, 844], [812, 375]]) {
      await page.setViewportSize({ width, height });
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth > innerWidth);
      assert.equal(overflow, false, `${engineName} BookingView overflow at ${width}x${height}`);
    }
    await page.setViewportSize({ width: 390, height: 844 });

    // 3. 订单详情「待确认完成」弹窗点击确认成功触发 API
    await page.goto(`${origin}/mobile/orders/101`);
    const telHref = await page.locator('.detail-tel-link').getAttribute('href');
    assert.equal(telHref, 'tel:13800138001', `${engineName} OrderDetailView tel link invalid`);
    await page.getByRole('button', { name: '确认完成' }).tap();
    const confirmDialog = page.locator('.van-dialog:visible');
    await confirmDialog.waitFor();
    await confirmDialog.locator('.van-dialog__confirm').tap();
    await confirmDialog.waitFor({ state: 'hidden' });
    assert.ok(
      apiCalls.some((c) => c.method === 'POST' && c.path.endsWith('/orders/101/confirm')),
      `${engineName} confirmOrder API not invoked`,
    );

    // 4. 紧急求助确认弹窗 + 回执拨号链接
    await page.goto(`${origin}/mobile/emergency`);
    await page.locator('#emg-desc').fill('测试老人跌倒求助演练');
    await page.locator('.submit-sos-btn').tap();
    const sosDialog = page.locator('.van-dialog:visible');
    await sosDialog.waitFor();
    await sosDialog.locator('.van-dialog__confirm').tap();
    await page.locator('.receipt-card').waitFor();
    const receiptTel = await page.locator('.contact-tel-btn').getAttribute('href');
    assert.equal(receiptTel, 'tel:0510-88886666', `${engineName} Emergency receipt missing clickable tel link`);

    assert.deepEqual(errors, [], `${engineName} Elder flows pageerror`);
  } finally {
    await page.close();
  }
}

async function verifyWorkerFlows(browser, engineName) {
  const { page, origin, errors, getUploadedFileMeta } = await createMockedPage(browser, 'worker');
  try {
    // 1. 工作台仅存在 1 个 <main> 地标，且四视口无横向溢出
    await page.goto(`${origin}/mobile/staff/workbench`);
    await page.getByText('我的服务安排').waitFor();
    const mainCount = await page.evaluate(() => document.querySelectorAll('main').length);
    assert.equal(mainCount, 1, `${engineName} WorkbenchView should not create nested <main>`);

    for (const [width, height] of [[320, 530], [375, 667], [390, 844], [812, 375]]) {
      await page.setViewportSize({ width, height });
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth > innerWidth);
      assert.equal(overflow, false, `${engineName} Workbench overflow at ${width}x${height}`);
    }
    await page.setViewportSize({ width: 390, height: 844 });

    // 2. 任务详情：验证 tel: 拨号链接 + 4500x3000 超大图客户端压缩为 JPEG 上传
    await page.goto(`${origin}/mobile/staff/tasks/101`);
    const telHref = await page.locator('.phone-call-link').getAttribute('href');
    assert.equal(telHref, 'tel:13800138001', `${engineName} StaffTaskDetailView phone link missing tel: prefix`);

    await page.getByRole('button', { name: '上门签到' }).tap();
    const uploaderInput = page.locator('.van-popup:visible input[type="file"]');
    await uploaderInput.waitFor({ state: 'attached' });
    const fileInputMeta = await uploaderInput.evaluate((el) => ({
      accept: el.getAttribute('accept'),
      capture: el.getAttribute('capture'),
      popupInBody: el.closest('.van-popup')?.parentElement === document.body,
    }));
    assert.equal(fileInputMeta.accept, 'image/*', `${engineName} uploader should accept image/*`);
    assert.equal(fileInputMeta.capture, null, `${engineName} uploader should not force capture`);
    assert.equal(fileInputMeta.popupInBody, true, `${engineName} check-in popup must teleport to body`);

    // 构造 4500x3000 高清 PNG（模拟 iPhone 高像素拍照超 4096px 限制）
    const bigPngBase64 = await page.evaluate(() => {
      const c = document.createElement('canvas');
      c.width = 4500;
      c.height = 3000;
      const ctx = c.getContext('2d');
      ctx.fillStyle = '#0f766e';
      ctx.fillRect(0, 0, 4500, 3000);
      ctx.fillStyle = '#ffffff';
      ctx.fillRect(400, 400, 1200, 800);
      return c.toDataURL('image/png').split(',')[1];
    });
    const bigPngBuffer = Buffer.from(bigPngBase64, 'base64');

    await uploaderInput.setInputFiles({
      name: 'IMG_9999.png',
      mimeType: 'image/png',
      buffer: bigPngBuffer,
    });

    // 等待压缩上传完成且确认签到按钮变为可用
    const confirmBtn = page.locator('.van-popup:visible').getByRole('button', { name: '确认上门签到' });
    await confirmBtn.waitFor();
    await page.waitForFunction(() => {
      const btns = Array.from(document.querySelectorAll('.van-popup button'));
      const target = btns.find((b) => b.textContent?.includes('确认上门签到'));
      return Boolean(target && !target.hasAttribute('disabled'));
    }, { timeout: 10000 });

    const uploaded = getUploadedFileMeta();
    assert.ok(uploaded, `${engineName} photo upload API was not called`);
    const inspected = await page.evaluate(async () => {
      const entry = window.__uploadedFiles?.at(-1);
      if (!entry) return null;
      const ab = await entry.blob.arrayBuffer();
      const head = Array.from(new Uint8Array(ab).slice(0, 3));
      const bmp = await createImageBitmap(entry.blob);
      const dims = { width: bmp.width, height: bmp.height };
      bmp.close();
      return {
        name: entry.name,
        type: entry.type,
        size: entry.size,
        isJpegMagic: head[0] === 0xff && head[1] === 0xd8 && head[2] === 0xff,
        ...dims,
      };
    });
    assert.ok(inspected, `${engineName} FormData uploaded file missing`);
    assert.ok(inspected.name.endsWith('.jpg'), `${engineName} compressed file should be .jpg, got ${inspected.name}`);
    assert.equal(inspected.type, 'image/jpeg', `${engineName} compressed mime should be image/jpeg`);
    assert.equal(inspected.isJpegMagic, true, `${engineName} compressed file should have JPEG magic bytes`);
    assert.ok(inspected.width <= 1600 && inspected.height <= 1600, `${engineName} compressed dims too large: ${inspected.width}x${inspected.height}`);
    assert.ok(inspected.size > 1000 && inspected.size < 5 * 1024 * 1024, `${engineName} compressed size out of range: ${inspected.size}`);

    assert.deepEqual(errors, [], `${engineName} Worker flows pageerror`);
  } finally {
    await page.close();
  }
}

function verifyPwaManifest() {
  const indexHtml = fs.readFileSync(new URL('index.html', `file:///${distDir.replace(/\\/g, '/')}`), 'utf8');
  assert.ok(indexHtml.includes('href="/mobile/manifest.json"'), 'dist/index.html must link /mobile/manifest.json');
  assert.ok(indexHtml.includes('href="/mobile/apple-touch-icon.png"'), 'dist/index.html must link apple-touch-icon.png');
  assert.ok(!indexHtml.includes('apple-mobile-web-app-capable'), 'dist/index.html should rely on manifest display:standalone instead of legacy apple-mobile-web-app-capable');

  const manifestPath = new URL('manifest.json', `file:///${distDir.replace(/\\/g, '/')}`);
  const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf8'));
  assert.equal(manifest.display, 'standalone');
  assert.equal(manifest.scope, './');
  assert.equal(manifest.start_url, './');
  assert.equal(manifest.id, './');

  for (const iconFile of ['apple-touch-icon.png', 'icon-192.png', 'icon-512.png']) {
    const buf = fs.readFileSync(new URL(iconFile, `file:///${distDir.replace(/\\/g, '/')}`));
    assert.deepEqual(Array.from(buf.subarray(0, 4)), [0x89, 0x50, 0x4e, 0x47], `${iconFile} must be a valid PNG`);
  }
}

verifyPwaManifest();

for (const engine of [webkit, chromium]) {
  const name = engine.name();
  const browser = await engine.launch();
  try {
    await verifyPortal(browser, name);
    await verifyLoginAndDialogs(browser, name);
    await verifyElderFlows(browser, name);
    await verifyWorkerFlows(browser, name);
    console.log(`[PASS] ${name}: portal + login/dialogs + elder + worker compat checks`);
  } finally {
    await browser.close();
  }
}
