/**
 * O que a conta da loja precisa para abrir cada tela: a mesma permissão que a API cobra ali. Basta uma da
 * lista; lista vazia é tela de todos. O menu e as páginas usam esta regra, para o painel não oferecer uma
 * tela que a API vai recusar.
 */
export const STORE_PAGE_PERMISSIONS: Record<string, string[]> = {
  '/painel': [],
  '/painel/pedidos': ['orders.view'],
  '/painel/entregadores': ['orders.dispatch'],
  '/cozinha': ['orders.view'],
  '/painel/catalogo': ['catalog.manage'],
  '/painel/horarios': ['hours.manage'],
  '/painel/pos': ['pos.manage'],
  '/painel/mesas': ['tables.manage'],
  '/painel/estoque': ['inventory.manage'],
  '/painel/promocoes': ['promotions.manage'],
  // Resumo, ganhos e relatórios pedem reports.view; despesas, payments.manage.
  '/painel/financeiro': ['reports.view', 'payments.manage'],
  '/painel/minha-pagina': ['settings.manage'],
  '/painel/assinatura': ['payments.manage'],
  '/painel/equipe': ['staff.manage', 'couriers.manage'],
  // A seção Conta é de todos; as outras têm permissão própria.
  '/painel/configuracoes': [],
};

/** Tela que não está na lista fica fechada: quem criar uma nova precisa declarar a permissão dela. */
export function canOpenStorePage(href: string, permissions: string[]): boolean {
  const accepted = STORE_PAGE_PERMISSIONS[href];
  if (!accepted) return false;
  return accepted.length === 0 || accepted.some((permission) => permissions.includes(permission));
}
