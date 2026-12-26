// Node 22.6+ with --experimental-strip-types, or Node 24.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { effectScope } from 'vue';
import { usePagedList } from '../src/composables/usePagedList.ts';

function setup(t, fetch) {
  const scope = effectScope();
  t.after(() => scope.stop());
  return scope.run(() => usePagedList(fetch));
}

for (const total of [0, 30, 31, 60, 102]) {
  test(`pagination visits all ${total} rows once`, async t => {
    const data = Array.from({ length: total }, (_, id) => ({ id }));
    const list = setup(t, async (pageNum, pageSize) => ({
      pageNum, pageSize, total,
      records: data.slice((pageNum - 1) * pageSize, pageNum * pageSize),
    }));
    await list.reload();
    for (let i = 1; i < Math.ceil(total / 30); i++) await list.loadMore();
    assert.deepEqual(list.rows.value, data);
    assert.equal(list.more.value, false);
  });
}

test('failed second page preserves rows and retries the same page', async t => {
  let fail = true;
  const list = setup(t, async pageNum => {
    if (pageNum === 2 && fail) throw Error('offline');
    return { pageNum, pageSize: 1, total: 2, records: [{ id: pageNum }] };
  });
  await list.reload();
  await list.loadMore();
  assert.deepEqual(list.rows.value, [{ id: 1 }]);
  assert.equal(list.failed.value, true);
  fail = false;
  await list.loadMore();
  assert.deepEqual(list.rows.value, [{ id: 1 }, { id: 2 }]);
  assert.equal(list.failed.value, false);
});

test('out-of-order responses cannot replace the latest tab or error state', async t => {
  const requests = [];
  const list = setup(t, () => new Promise((resolve, reject) => requests.push({ resolve, reject })));
  const all = [list.reload(), list.reload(), list.reload()];
  const page = id => ({ pageNum: 1, pageSize: 30, total: 1, records: [{ id }] });
  requests[2].resolve(page(3));
  requests[1].reject(Error('stale'));
  requests[0].resolve(page(1));
  await Promise.all(all);
  assert.deepEqual(list.rows.value, [{ id: 3 }]);
  assert.equal(list.failed.value, false);
  assert.equal(list.busy.value, false);
});
