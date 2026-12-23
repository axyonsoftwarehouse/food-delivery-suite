export type AdminTab = { id: string; label: string; permission: string };

/** Abas de Promoções: cada uma lê uma parte da API que cobra a sua própria permissão. */
export const ADMIN_PROMO_TABS: AdminTab[] = [
  { id: 'campaigns', label: 'Campanhas', permission: 'promotions.manage' },
  { id: 'banners', label: 'Banners', permission: 'promotions.manage' },
  { id: 'ads', label: 'Anúncios', permission: 'promotions.manage' },
  { id: 'cuisines', label: 'Cozinhas', permission: 'catalog.manage' },
  { id: 'subscriptions', label: 'Assinaturas', permission: 'settings.manage' },
  { id: 'reviews', label: 'Avaliações', permission: 'customers.manage' },
  { id: 'cashback', label: 'Cashback', permission: 'promotions.manage' },
  { id: 'reasons', label: 'Motivos', permission: 'orders.manage' },
  { id: 'refunds', label: 'Reembolsos', permission: 'orders.manage' },
  { id: 'messages', label: 'Mensagens', permission: 'settings.manage' },
  { id: 'loyalty', label: 'Fidelidade', permission: 'customers.manage' },
  { id: 'referrals', label: 'Indicações', permission: 'customers.manage' },
];

export const ADMIN_FINANCE_TABS: AdminTab[] = [
  { id: 'payments', label: 'Pagamentos', permission: 'finance.view' },
  { id: 'earnings', label: 'Histórico', permission: 'reports.view' },
  { id: 'expenses', label: 'Despesas', permission: 'finance.view' },
  { id: 'ledger', label: 'Extrato', permission: 'finance.view' },
];

const anyOf = (tabs: AdminTab[]) => [...new Set(tabs.map((tab) => tab.permission))];

/**
 * O que o administrador com papel restrito precisa para abrir cada tela: a mesma permissão que a API cobra ali
 * (AdminPermissions.java). Basta uma da lista; lista vazia é tela de todos. A regra da loja fica em store-access.ts.
 */
export const ADMIN_PAGE_PERMISSIONS: Record<string, string[]> = {
  '/painel': [],
  '/painel/observabilidade': ['dashboard.view'],
  '/painel/zonas': ['zones.manage'],
  '/painel/relatorios': ['reports.view'],
  '/painel/clientes': ['customers.manage'],
  '/painel/lojas': ['reports.view'],
  '/painel/suporte': ['support.view'],
  '/painel/promocoes': anyOf(ADMIN_PROMO_TABS),
  '/painel/conteudo': ['settings.manage'],
  '/painel/financeiro': anyOf(ADMIN_FINANCE_TABS),
  '/painel/cupons': ['promotions.manage'],
  '/painel/equipe': ['restaurants.manage', 'admin.manage'],
  // A seção Conta é de todos; as outras têm permissão própria.
  '/painel/configuracoes': [],
  // Fora do menu, mas abrem pelo endereço (e pelo sino de avisos, no caso dos pedidos).
  '/painel/pedidos': ['orders.manage'],
  '/painel/operacao': ['restaurants.manage', 'couriers.manage', 'settings.manage'],
};

export function openTabs(tabs: AdminTab[], permissions: string[]): AdminTab[] {
  return tabs.filter((tab) => permissions.includes(tab.permission));
}

/** Tela que não está na lista fica fechada: quem criar uma nova precisa declarar a permissão dela. */
export function canOpenAdminPage(href: string, permissions: string[]): boolean {
  const accepted = ADMIN_PAGE_PERMISSIONS[href];
  if (!accepted) return false;
  return accepted.length === 0 || accepted.some((permission) => permissions.includes(permission));
}
