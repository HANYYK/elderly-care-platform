import { chromium, webkit } from 'playwright';
import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';

const dist = fileURLToPath(new URL('../../frontend/mobile-web/dist/', import.meta.url));
const tabs = {
  elder: ['home', 'services', 'orders', 'profile'],
  family: ['home', 'booking', 'orders', 'profile'],
  worker: ['staff/workbench', 'staff/tasks', 'staff/schedule', 'staff/messages', 'staff/profile'],
};

async function check(browser, role, paths) {
  const page = await browser.newPage({ hasTouch: true, isMobile: true, viewport: {width: 390, height: 750} });
  page.setDefaultTimeout(9000);
  page.setDefaultNavigationTimeout(30000);
  page.on('requestfinished', r => {
    if (r.timing().responseEnd > 3000) console.warn('Slow response',r.url(),r.timing().responseEnd);
  });
  page.on('requestfailed', r => console.warn(r.url(),r.failure()));
  page.on('response', r => { if (r.status() >= 400) console.warn(r.url(),r.status()); });
  await page.addInitScript(()=>{window.trace=[]; for(const t of ['touchstart','click'])document.addEventListener(t,e=>window.trace.push([t,e.target.outerHTML.slice(0,90),innerWidth]),true)});
  const errors = [];
  page.on('pageerror', e => errors.push(e.message));
  await page.addInitScript(() => localStorage.setItem('yilin_mobile_token', 'test'));
  const origin = 'https://' + role + '.truse.cn';
  await page.route('**/*', route => {
    const url = new URL(route.request().url());
    if (url.origin !== origin) return route.abort();
    const path = url.pathname;
    if (path.startsWith('/mobile/')) {
      if (process.argv.includes('--live')) return route.continue();
      return route.fulfill({path: dist + (path.includes('.') ? path.slice(8) : 'index.html')});
    }
    const records = path.endsWith('/elders') ? [{id:1, name:'测试老人', communityId:1}] : [];
    let data = {records, total:records.length};
    if (path.endsWith('/auth/me')) data = {id:1, roles:[role.toUpperCase()], realName:'测试', permissions:[]};
    if (/service-items|communities|\/mine/.test(path)) data = [];
    if (path.endsWith('/service-items')) data = [
      {id:1, communityId:1, itemName:'测试保洁', category:'CLEANING', durationMinutes:60, price:30, status:1},
    ];
    if (path.includes('unread')) data = 0;
    return route.fulfill({json:{code:200, data}});
  });
  const base = origin + '/mobile/';
  await page.goto(base + paths[0]);
  const nav = page.locator('.van-tabbar-item');
  const sizes = [[320,530],[812,375],[390,780]];
  if (role === 'elder') sizes.push([1280,800]);
  for (const [width,height] of sizes) {
    await page.setViewportSize({width,height});
    await page.waitForFunction(h => getComputedStyle(document.documentElement)
      .getPropertyValue('--app-height') === h + 'px', height);
    for (let i=1; i<=paths.length; i++) {
      const index = i % paths.length;
      await page.locator('.mobile-content').evaluate(el => el.scrollTop = el.scrollHeight);
      if (role === 'elder') {
        const rect = await nav.nth(index).boundingBox();
        assert.ok(rect);
        const x = rect.x + rect.width / 2;
        // 实际触屏坐标，覆盖图标、文字和底部留白，避免自动滚动掩盖遮挡。
        const y = width === 320 ? height - 4 : rect.y + (width === 812 ? 16 : 53);
        const hit = await page.evaluate(({ x, y }) =>
          document.elementFromPoint(x, y)?.closest('.van-tabbar-item')?.textContent, {x, y});
        assert.equal(hit, await nav.nth(index).textContent(), `底部导航触点被遮挡 ${width} ${height} ${JSON.stringify(rect)}`);
        if (width === 1280) await page.mouse.click(x, y);
        else await page.touchscreen.tap(x, y);
      } else {
        await nav.nth(index).tap({position:{x:18,y:42}});
      }
      await page.waitForURL(base + paths[index]).catch(async e => {
        console.error(role,width,paths[index],page.url(),errors,await nav.nth(index).boundingBox(),await page.evaluate(()=>window.trace.slice(-4)));
        throw e;
      });
      await page.locator('.van-tabbar-item--active').waitFor();
      assert.equal(await nav.count(),paths.length);
      assert.ok(await page.evaluate(() => {
        const tab = document.querySelector('.van-tabbar').getBoundingClientRect();
        const body = document.querySelector('.mobile-content').getBoundingClientRect();
        const bottomLimit = document.querySelector('.elder-tabs') ? innerHeight : innerHeight - 9;
        return tab.bottom <= bottomLimit && body.bottom <= tab.top + 1 && body.height > 60;
      }));
      if (paths[index] === 'booking') {
        await page.locator('.bar-submit-btn').tap({trial:true});
        assert.ok(await page.evaluate(() => document.querySelector('.sticky-booking-bar').getBoundingClientRect().bottom <= document.querySelector('.van-tabbar').getBoundingClientRect().top + 1));
      }
      if (paths[index] === 'profile' && width === 390) {
        await page.getByText('修改个人资料',{exact:true}).first().tap();
        await page.locator('.van-popup:visible .van-popup__close-icon').tap();
        await page.locator('.van-overlay:visible').waitFor({state:'hidden'});
      }
    }
  }
  if (role === 'elder') {
    // 模拟 34px 安全区，图标应保持在安全区上方，链接延伸到视口底边。
    await page.setViewportSize({width:390,height:844});
    await page.waitForFunction(() => getComputedStyle(document.documentElement)
      .getPropertyValue('--app-height') === '844px');
    await page.addStyleTag({content: '.elder-tabs { --dock-inset: 34px !important; }'});
    assert.ok(await nav.evaluateAll(links => links.every(link => {
      const rect = link.getBoundingClientRect();
      return Math.abs(rect.bottom - innerHeight) < 1 &&
        link.querySelector('.van-tabbar-item__icon').getBoundingClientRect().bottom <= innerHeight - 34 &&
        link.contains(document.elementFromPoint(rect.x + rect.width / 2, innerHeight - 2));
    })));
    await page.touchscreen.tap(145, 842);
    await page.waitForURL(base + 'services');
  }
  if (role !== 'worker') {
    await page.goto(base+'emergency');
    const sos = page.locator('.submit-sos-btn');
    await sos.tap({trial:true});
    assert.equal(await sos.evaluate(el=>el.form?.id),'emergency-report');
  }
  assert.deepEqual(errors,[]);
  await page.close();
  console.log(browser.browserType().name(),role,'OK');
}

for (const engine of [webkit,chromium]) {
  const browser = await engine.launch();
  try {
    await Promise.all(Object.entries(tabs).map(([role, paths]) => check(browser,role,paths)));
  } finally {
    await browser.close();
  }
}
