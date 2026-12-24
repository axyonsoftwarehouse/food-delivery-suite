// O defeito só aparece a oeste de Greenwich: sem fixar o fuso, o teste passaria no CI (UTC) com o código errado.
process.env.TZ = 'America/Sao_Paulo';

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { dayLabel, localDaysAgo, localToday } from './date-only.ts';

test('data sem hora aparece no mesmo dia em que foi gravada', () => {
  assert.equal(dayLabel('2026-12-23'), '23/12/2026');
  assert.equal(dayLabel('2027-01-01'), '01/01/2027');
});

test('hoje é o dia de quem usa a tela, mesmo depois das 21h', () => {
  assert.equal(localToday(new Date('2026-12-24T00:30:00Z')), '2026-12-23');
  assert.equal(localToday(new Date('2027-01-01T02:59:00Z')), '2026-12-31');
  assert.equal(localToday(new Date('2027-01-01T03:00:00Z')), '2027-01-01');
});

test('filtros de hoje e de 7 dias incluem a noite de hoje', () => {
  const night = new Date('2026-12-24T00:30:00Z'); // 21h30 de 23/12 em Brasília
  assert.equal(localDaysAgo(0, night), '2026-12-23');
  assert.equal(localDaysAgo(6, night), '2026-12-17');
  assert.equal(localDaysAgo(29, night), '2026-11-24');
});
