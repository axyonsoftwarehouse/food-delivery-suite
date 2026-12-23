import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { emptyWhenForbidden } from './empty-when-forbidden.ts';

// Erro com o código HTTP, como o ApiError do app-context (sem importar React no teste).
const failure = (status: number) => Promise.reject(Object.assign(new Error('falhou'), { status }));

test('lista recusada por falta de permissão vira lista vazia', async () => {
  assert.deepEqual(await emptyWhenForbidden(failure(403)), []);
});

test('lista permitida passa intacta', async () => {
  assert.deepEqual(await emptyWhenForbidden(Promise.resolve([{ id: 1 }])), [{ id: 1 }]);
});

test('sessão vencida, erro do servidor e queda da rede continuam sendo erro', async () => {
  await assert.rejects(emptyWhenForbidden(failure(401)));
  await assert.rejects(emptyWhenForbidden(failure(500)));
  await assert.rejects(emptyWhenForbidden(Promise.reject(new TypeError('Failed to fetch'))));
});

// O contexto é React e não roda no node --test: o texto dele garante que nenhuma dessas listas derruba a entrada.
test('pedidos e entregadores do administrador passam pela proteção em toda consulta', () => {
  const source = readFileSync(new URL('./app-context.tsx', import.meta.url), 'utf8');
  for (const call of ["api<Order[]>('/orders')", "api<Courier[]>('/admin/couriers')"]) {
    const total = source.split(call).length - 1;
    assert.ok(total > 0, call);
    assert.equal(source.split(`emptyWhenForbidden(${call})`).length - 1, total, call);
  }
});
