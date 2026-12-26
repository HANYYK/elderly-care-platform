import { test } from 'node:test';
import assert from 'node:assert/strict';
import { planDates } from '../src/composables/planDates.ts';

test('one-off booking keeps the selected date', () => {
  assert.deepEqual(planDates('2026-12-31', 'once', 4, []), ['2026-12-31']);
});

test('daily plan crosses month and leap day', () => {
  assert.deepEqual(planDates('2028-02-28', 'daily', 3, []), ['2028-02-28','2028-02-29','2028-03-01']);
});

test('weekly plan is ordered and counts occurrences, not weeks', () => {
  assert.deepEqual(planDates('2026-12-28', 'weekly', 4, [5,1,3,3]),
    ['2026-12-28','2026-12-30','2027-01-01','2027-01-04']);
});

test('date preview respects the 90-day horizon and 24 booking limit', () => {
  assert.equal(planDates('2026-12-28', 'weekly', 24, [1]).length, 13);
  assert.equal(planDates('2026-12-28', 'daily', 25, []).length, 0);
  assert.equal(planDates('2026-12-28', 'daily', 24, []).length, 24);
});
