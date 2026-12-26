import { chromium, webkit } from 'playwright';
import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';

// Build mobile-web first. Intercept all requests so no real orders or alerts can be sent.
const dist = new URL('../../frontend/mobile-web/dist/', import.meta.url);
for (const engine of [chromium, webkit]) {
  const browser = await engine.launch();
  const page = await browser.newPage({ viewport: { width: 375, height: 812 } });
  page.setDefaultTimeout(3500);
  const errors = [];
  page.on('pageerror', err => errors.push(err.message));
  let role = 'FAMILY', status = 'COMPLETED', failOnce = true;
  const reports = [];
  await page.addInitScript(() => localStorage.setItem('yilin_mobile_token', 'mock'));
  await page.route('**/*', async route => {
    const req = route.request();
    const path = new URL(req.url()).pathname;
    if (!path.startsWith('/api/v1/')) {
      const asset = path.startsWith('/assets/') ? path.slice(1) : 'index.html';
      return route.fulfill({ path: fileURLToPath(new URL(asset, dist)) });
    }
    let data = null;
    switch (path.slice(7)) {
      case '/auth/me': data = { id: 7, roles: [role], userType: role, communityId: 1 }; break;
      case '/elders':
        if (failOnce) {
          failOnce = false;
          return route.fulfill({ json: { code: 500, message: '模拟断网' } });
        }
        data = { records: [
          { id: 1, communityId: 1, name: '甲', address: '甲住址' },
          { id: 2, communityId: 2, name: '乙', address: '' },
        ] }; break;
      case '/system/communities': data = [{ id: 1, contactPhone: '13800000000' }]; break;
      case '/emergencies/mine': data = []; break;
      case '/emergencies':
        reports.push(req.postDataJSON());
        data = { ...reports.at(-1), id: 9, eventStatus: 'REPORTED' }; break;
      case '/orders/3':
        data = { id: 3, orderNo: 'TEST', elderId: 2, serviceItemId: 8, orderStatus: status, communityId: 1 }; break;
      case '/service-items':
        data = [7, 8].map(id => ({ id, itemName: '项目' + id, communityId: null, category: 'CLEANING', durationMinutes: 30 })); break;
    }
    return route.fulfill({ json: { code: 200, data } });
  });
  const go = path => page.goto('http://localhost' + path);
  const see = text => page.getByText(text, { exact: false }).first().waitFor();
  try {
    await go('/emergency');
    await page.getByText('重新加载').click();
    await see('13800000000');
    await page.locator('#emg-desc').fill('甲的情况');
    await page.locator('.elder-chip').nth(1).click();
    assert.equal(await page.locator('#emg-location').inputValue(), '');
    assert.equal(await page.locator('#emg-desc').inputValue(), '');
    assert.equal(await page.locator('a[href="tel:13800000000"]').count(), 0);
    await page.getByText('快速向社区求助').click();
    await see('请填写发生地点');
    assert.equal(reports.length, 0);
    await page.locator('#emg-location').fill('乙住址');
    await page.getByText('快速向社区求助').click();
    await page.locator('.van-dialog__cancel').click();
    await page.locator('.van-dialog').waitFor({ state: 'hidden' });
    assert.equal(reports.length, 0);
    await page.getByText('快速向社区求助').click();
    await see('发生地点：乙住址');
    assert.equal(reports.length, 0);
    await page.locator('.van-dialog__confirm').click();
    await see('等待受理');
    assert.deepEqual(reports.map(r => [r.elderId, r.locationText, r.eventType, r.severityLevel]), [[2, '乙住址', 'OTHER', 'HIGH']]);
    await go('/orders/3');
    await page.getByText('再约一次').click();
    await see('项目8');
    assert.equal(await page.locator('.family-bar-name').innerText(), '乙');
    await go('/booking?elderId=2&serviceItemId=99');
    await see('原项目暂不可用');
    assert(await page.locator('.bar-submit-btn').isDisabled());
    await go('/booking?elderId=99&serviceItemId=8');
    await see('无法为原订单中的老人预约');
    status = 'ACCEPTED';
    await go('/orders/3');
    await see('需要改期或取消');
    role = 'WORKER';
    await go('/staff/tasks/3');
    await see('现场遇到困难');
    await see('13800000000');
    assert.deepEqual(errors, []);
    console.log(engine.name(), 'passed');
  } catch (error) {
    console.error(errors, await page.locator('body').innerText());
    throw error;
  } finally {
    await browser.close();
  }
}

