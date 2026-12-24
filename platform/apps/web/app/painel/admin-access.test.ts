import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ADMIN_FINANCE_TABS, ADMIN_PAGE_PERMISSIONS, ADMIN_PROMO_TABS, canOpenAdminPage, openTabs } from './admin-access.ts';

const read = (path: string) => readFileSync(new URL(path, import.meta.url), 'utf8');
const visible = (permissions: string[]) => Object.keys(ADMIN_PAGE_PERMISSIONS).filter((href) => canOpenAdminPage(href, permissions));

test('administrador sem nenhuma permissão fica com a visão geral e a própria conta', () => {
  assert.deepEqual(visible([]), ['/painel', '/painel/configuracoes']);
});

test('quem só vê relatórios abre relatórios, lojas e o histórico do financeiro', () => {
  assert.deepEqual(visible(['reports.view']), ['/painel', '/painel/relatorios', '/painel/lojas', '/painel/financeiro', '/painel/configuracoes']);
  assert.deepEqual(openTabs(ADMIN_FINANCE_TABS, ['reports.view']).map((tab) => tab.id), ['earnings']);
});

test('quem cuida dos clientes vê em Promoções só avaliações, fidelidade e indicações', () => {
  assert.equal(canOpenAdminPage('/painel/promocoes', ['customers.manage']), true);
  assert.deepEqual(openTabs(ADMIN_PROMO_TABS, ['customers.manage']).map((tab) => tab.id), ['reviews', 'loyalty', 'referrals']);
});

test('equipe abre para quem cadastra restaurantes ou administra papéis', () => {
  assert.equal(canOpenAdminPage('/painel/equipe', ['restaurants.manage']), true);
  assert.equal(canOpenAdminPage('/painel/equipe', ['admin.manage']), true);
  assert.equal(canOpenAdminPage('/painel/equipe', ['team.manage']), false);
});

test('tela fora da lista fica fechada até alguém declarar a permissão dela', () => {
  assert.equal(canOpenAdminPage('/painel/tela-nova', ['dashboard.view']), false);
});

test('página com abas abre exatamente quando alguma aba abre', () => {
  for (const [href, tabs] of [['/painel/promocoes', ADMIN_PROMO_TABS], ['/painel/financeiro', ADMIN_FINANCE_TABS]] as const) {
    for (const permission of new Set([...Object.values(ADMIN_PAGE_PERMISSIONS).flat(), 'audit.view', 'files.view'])) {
      assert.equal(canOpenAdminPage(href, [permission]), openTabs(tabs, [permission]).length > 0, `${href} com ${permission}`);
    }
  }
});

// O layout e as páginas são componentes React e não rodam no node --test: aqui o texto deles garante o uso da regra.
const layout = read('./layout.tsx');
const adminMenu = layout.slice(layout.indexOf('const menuFor')).match(/\n {2}admin: \[([\s\S]*?)\n {2}\],/)?.[1] ?? '';
const adminMenuHrefs = [...adminMenu.matchAll(/href: '([^']+)'/g)].map((match) => match[1]);

test('todo item do menu da administração tem a permissão declarada', () => {
  assert.ok(adminMenuHrefs.length > 10);
  for (const href of adminMenuHrefs) assert.ok(href in ADMIN_PAGE_PERMISSIONS, href);
  assert.match(layout, /canOpenAdminPage\(item\.href, permissions\)/);
});

test('toda tela da administração está no menu, menos Pedidos, que abre pelo sino', () => {
  assert.deepEqual(Object.keys(ADMIN_PAGE_PERMISSIONS).filter((href) => !adminMenuHrefs.includes(href)), ['/painel/pedidos']);
});

test('a operação das lojas abre para quem cuida de lojas, entregadores ou módulos', () => {
  for (const permission of ['restaurants.manage', 'couriers.manage', 'settings.manage']) assert.equal(canOpenAdminPage('/painel/operacao', [permission]), true, permission);
  assert.equal(canOpenAdminPage('/painel/operacao', ['reports.view']), false);
});

test('toda página restrita da administração confere a permissão antes de abrir', () => {
  for (const [href, permissions] of Object.entries(ADMIN_PAGE_PERMISSIONS)) {
    if (!permissions.length) continue;
    assert.ok(read(`.${href.replace('/painel', '')}/page.tsx`).includes(`<AdminGate href="${href}">`), href);
  }
});

const adminPermissionsJava = read('../../../api-java/src/main/java/com/foodie/api/admin/AdminPermissions.java');
const constants = Object.fromEntries([...adminPermissionsJava.matchAll(/String ([A-Z_]+) = "([^"]+)"/g)].map((match) => [match[1], match[2]]));

test('as permissões usadas existem na API', () => {
  const used = [...Object.values(ADMIN_PAGE_PERMISSIONS).flat(), ...[...ADMIN_PROMO_TABS, ...ADMIN_FINANCE_TABS].map((tab) => tab.permission)];
  for (const permission of used) assert.ok(Object.values(constants).includes(permission), permission);
});

// Cada controlador abaixo cobra uma única permissão em todas as rotas de administração que a tela usa.
test('a permissão de cada tela é a que o controlador da API cobra', () => {
  const required = (file: string) => {
    const java = read(`../../../api-java/src/main/java/com/foodie/api/${file}`);
    return [...new Set([...java.matchAll(/AdminPermissions\.([A-Z_]+)/g)].map((match) => constants[match[1]]).filter(Boolean))];
  };
  const pages: [string, string][] = [
    ['admin/DashboardController.java', 'dashboard.view'],
    ['admin/SentryController.java', ADMIN_PAGE_PERMISSIONS['/painel/observabilidade'][0]],
    ['admin/ReportsController.java', ADMIN_PAGE_PERMISSIONS['/painel/relatorios'][0]],
    ['admin/TenantHealthController.java', ADMIN_PAGE_PERMISSIONS['/painel/lojas'][0]],
    ['admin/CustomerController.java', ADMIN_PAGE_PERMISSIONS['/painel/clientes'][0]],
    ['content/ContentController.java', ADMIN_PAGE_PERMISSIONS['/painel/conteudo'][0]],
    ['orders/CouponController.java', ADMIN_PAGE_PERMISSIONS['/painel/cupons'][0]],
  ];
  const promo = (id: string) => ADMIN_PROMO_TABS.find((tab) => tab.id === id)?.permission ?? '';
  pages.push(
    ['commerce/CommerceController.java', promo('campaigns')],
    ['commerce/CommerceController.java', promo('banners')],
    ['commerce/AdvertisementController.java', promo('ads')],
    ['catalog/CuisineController.java', promo('cuisines')],
    ['subscriptions/SubscriptionController.java', promo('subscriptions')],
    ['messaging/MessagingController.java', promo('messages')],
    ['orders/ReviewModerationController.java', promo('reviews')],
  );
  for (const [file, permission] of pages) assert.deepEqual(required(file), [permission], file);
});
