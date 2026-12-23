import { test } from 'node:test';
import assert from 'node:assert/strict';
import { couponStatus } from './coupon-format.ts';

const NOW = new Date('2026-12-22T12:00:00Z').getTime();

test('cupom com a validade vencida aparece como vencido, não como ativo', () => {
  assert.deepEqual(couponStatus({ active: true, expires_at: '2026-12-11T12:00:00Z' }, NOW), { label: 'vencido', usable: false });
});

test('cupom dentro da validade ou sem validade aparece como ativo', () => {
  assert.deepEqual(couponStatus({ active: true, expires_at: '2026-12-23T12:00:00Z' }, NOW), { label: 'ativo', usable: true });
  assert.deepEqual(couponStatus({ active: true, expires_at: null }, NOW), { label: 'ativo', usable: true });
});

test('cupom desligado pela loja aparece como inativo, mesmo vencido', () => {
  assert.deepEqual(couponStatus({ active: false, expires_at: '2026-12-11T12:00:00Z' }, NOW), { label: 'inativo', usable: false });
});
