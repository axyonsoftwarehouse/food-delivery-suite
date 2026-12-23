import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { STORE_PAGE_PERMISSIONS, canOpenStorePage } from './store-access.ts';

const visible = (permissions: string[]) => Object.keys(STORE_PAGE_PERMISSIONS).filter((href) => canOpenStorePage(href, permissions));

test('conta de balcão só vê pedidos, cozinha, PDV e o que é de todos', () => {
  assert.deepEqual(visible(['orders.view', 'pos.manage']), ['/painel', '/painel/pedidos', '/cozinha', '/painel/pos', '/painel/configuracoes']);
});

test('conta sem nenhuma permissão fica com a visão geral e as configurações da própria conta', () => {
  assert.deepEqual(visible([]), ['/painel', '/painel/configuracoes']);
});

test('financeiro abre para quem vê relatórios ou cuida dos pagamentos', () => {
  assert.equal(canOpenStorePage('/painel/financeiro', ['reports.view']), true);
  assert.equal(canOpenStorePage('/painel/financeiro', ['payments.manage']), true);
  assert.equal(canOpenStorePage('/painel/financeiro', ['orders.view']), false);
});

test('equipe abre para quem cuida só dos entregadores', () => {
  assert.equal(canOpenStorePage('/painel/equipe', ['couriers.manage']), true);
});

test('tela fora da lista fica fechada até alguém declarar a permissão dela', () => {
  assert.equal(canOpenStorePage('/painel/tela-nova', ['orders.view']), false);
});

// O layout é um componente React e não roda no node --test: aqui o texto dele garante que todo item da loja está na lista.
test('todo item do menu da loja tem a permissão declarada', () => {
  const layout = readFileSync(new URL('./layout.tsx', import.meta.url), 'utf8');
  const items = layout.slice(layout.indexOf('const menuFor')).match(/\n {2}restaurant: \[([\s\S]*?)\n {2}\],/)?.[1] ?? '';
  const hrefs = [...items.matchAll(/href: '([^']+)'/g)].map((match) => match[1]);
  assert.deepEqual([...hrefs].sort(), Object.keys(STORE_PAGE_PERMISSIONS).sort());
});

test('as permissões usadas existem na API', () => {
  const java = readFileSync(new URL('../../../api-java/src/main/java/com/foodie/api/permissions/Permissions.java', import.meta.url), 'utf8');
  const known = [...java.matchAll(/String [A-Z_]+ = "([^"]+)"/g)].map((match) => match[1]);
  for (const permission of Object.values(STORE_PAGE_PERMISSIONS).flat()) assert.ok(known.includes(permission), permission);
});
