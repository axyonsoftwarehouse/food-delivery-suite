'use client';

import { useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import { usePathname, useRouter } from 'next/navigation';
import { api, useApp } from '../app-context';
import { subscriptionBanner } from '../subscription-format';
import NotificationsBell from '../NotificationsBell';
import ThemeToggle from '../ThemeToggle';
import { Icon, type IconName } from '../icons';
import { SETTINGS_GROUP_SECTIONS } from './configuracoes/sections';
import { canOpenAdminPage } from './admin-access';
import { canOpenStorePage } from './store-access';

const ROLE_LABELS: Record<string, string> = { admin: 'Administração', restaurant: 'Restaurante', kitchen: 'Cozinha', courier: 'Entregas', customer: 'Cliente' };


type SubItem = { href: string; label: string; permission?: string };
type Item = { href: string; label: string; icon: IconName; module?: string; children?: SubItem[] };

const CONFIG_CHILDREN: Record<'admin' | 'restaurant', SubItem[]> = {
  admin: [
    { href: '/painel/configuracoes/conta', label: 'Conta' },
    ...SETTINGS_GROUP_SECTIONS.map((section) => ({ href: `/painel/configuracoes/${section.slug}`, label: section.label, permission: 'settings.manage' })),
    { href: '/painel/configuracoes/auditoria', label: 'Trilha administrativa', permission: 'audit.view' },
  ],
  restaurant: [
    { href: '/painel/configuracoes/conta', label: 'Conta' },
    { href: '/painel/configuracoes/loja', label: 'Loja', permission: 'settings.manage' },
    { href: '/painel/configuracoes/pagamentos', label: 'Pagamentos', permission: 'payments.manage' },
  ],
};

// A permissão de cada item fica em admin-access.ts e store-access.ts, as mesmas regras que as páginas usam.
const menuFor: Record<string, Item[]> = {
  admin: [
    { href: '/painel', label: 'Visão geral', icon: 'home' },
    { href: '/painel/observabilidade', label: 'Observabilidade', icon: 'activity' },
    { href: '/painel/zonas', label: 'Zonas e cobertura', icon: 'map-pin' },
    { href: '/painel/relatorios', label: 'Relatórios', icon: 'chart' },
    { href: '/painel/clientes', label: 'Clientes', icon: 'users' },
    { href: '/painel/lojas', label: 'Lojas', icon: 'store' },
    { href: '/painel/operacao', label: 'Operação das lojas', icon: 'grid' },
    { href: '/painel/suporte', label: 'Suporte', icon: 'help' },
    { href: '/painel/promocoes', label: 'Promoções', icon: 'megaphone' },
    { href: '/painel/conteudo', label: 'Conteúdo', icon: 'file' },
    { href: '/painel/financeiro', label: 'Financeiro', icon: 'wallet' },
    { href: '/painel/cupons', label: 'Cupons', icon: 'ticket' },
    { href: '/painel/equipe', label: 'Equipe e acessos', icon: 'shield' },
    { href: '/painel/configuracoes', label: 'Configurações', icon: 'settings', children: CONFIG_CHILDREN.admin },
  ],
  restaurant: [
    { href: '/painel', label: 'Visão geral', icon: 'home' },
    { href: '/painel/pedidos', label: 'Pedidos', icon: 'receipt' },
    { href: '/painel/entregadores', label: 'Entregadores', icon: 'map-pin' },
    { href: '/cozinha', label: 'Cozinha (KDS)', icon: 'utensils' },
    { href: '/painel/catalogo', label: 'Catálogo', icon: 'book' },
    { href: '/painel/horarios', label: 'Horários', icon: 'clock' },
    { href: '/painel/pos', label: 'PDV', icon: 'cash' },
    { href: '/painel/mesas', label: 'Mesas', icon: 'grid' },
    { href: '/painel/estoque', label: 'Estoque', icon: 'box', module: 'inventory' },
    { href: '/painel/promocoes', label: 'Promoções', icon: 'megaphone', module: 'marketing' },
    { href: '/painel/financeiro', label: 'Financeiro', icon: 'wallet', module: 'finance' },
    { href: '/painel/minha-pagina', label: 'Minha página', icon: 'store', module: 'storefront' },
    { href: '/painel/assinatura', label: 'Assinatura', icon: 'card' },
    { href: '/painel/equipe', label: 'Equipe e acessos', icon: 'shield' },
    { href: '/painel/configuracoes', label: 'Configurações', icon: 'settings', children: CONFIG_CHILDREN.restaurant },
  ],
};

export default function PainelLayout({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const { user, initializing, connection, lastSync, busy, message, newOrderNotice, setNewOrderNotice, logout, permissions, modules, catalog } = useApp();
  const [drawer, setDrawer] = useState(false);

  const titleRef = useRef('');

  useEffect(() => { setDrawer(false); }, [pathname]);

  // Faixa da assinatura (checklist A6): só para quem pode pagar a assinatura da loja. Relê a cada troca de
  // página para sumir logo depois do pagamento.
  const [subscriptionStatus, setSubscriptionStatus] = useState<string | null>(null);
  const canPaySubscription = user?.role === 'restaurant' && permissions.includes('payments.manage');
  useEffect(() => {
    if (!canPaySubscription) { setSubscriptionStatus(null); return; }
    let alive = true;
    api<{ subscription: { status: string } | null }>('/restaurant/subscription')
      .then((snapshot) => { if (alive) setSubscriptionStatus(snapshot.subscription?.status ?? null); })
      .catch(() => { if (alive) setSubscriptionStatus(null); });
    return () => { alive = false; };
  }, [canPaySubscription, pathname]);
  const approval = user?.role === 'restaurant' ? catalog.restaurants.find((store) => store.id === user.restaurantId)?.approval : null;
  const banner = subscriptionBanner(subscriptionStatus, approval);

  // O topo já mostra o nome da página: some com o título de bloco que só repete esse nome.
  useEffect(() => {
    const root = document.querySelector('.painel-page');
    if (!root) return;
    const mark = () => root.querySelectorAll('.panel-heading h2, .ui-card__title').forEach((heading) => heading.classList.toggle('is-page-title', heading.textContent?.trim() === titleRef.current));
    mark();
    const observer = new MutationObserver(mark);
    observer.observe(root, { childList: true, subtree: true, characterData: true });
    return () => observer.disconnect();
  });

  useEffect(() => {
    if (initializing) return;
    if (!user) router.replace('/entrar');
    else if (user.role === 'customer') router.replace('/loja');
    else if (user.role === 'kitchen') router.replace('/cozinha');
    else if (user.role === 'courier') router.replace('/entregas');
  }, [initializing, user, router]);

  if (initializing || !user || user.role === 'customer' || user.role === 'kitchen' || user.role === 'courier') {
    return <main className="app-loading" role="status"><span className="app-loading-brand"><span className="app-loading-mark"><Icon name="sparkle" /></span>feastly<span>.</span></span><p>{'Carregando painel...'}</p></main>;
  }

  const menu = (menuFor[user.role] ?? [])
    .filter((item) => !item.module || user.role !== 'restaurant' || modules.includes(item.module))
    .filter((item) => user.role === 'restaurant' ? canOpenStorePage(item.href, permissions) : canOpenAdminPage(item.href, permissions))
    .map((item) => item.children ? { ...item, children: item.children.filter((child) => !child.permission || permissions.includes(child.permission)) } : item);

  const timeLocale = 'pt-BR';
  const syncedAt = lastSync ? lastSync.toLocaleTimeString(timeLocale) : '';

  const current = menu.find((item) => item.href === pathname) ?? menu.find((item) => item.href !== '/painel' && pathname.startsWith(item.href));
  const firstName = user.name.split(' ')[0];
  const title = !current || current.href === '/painel' ? `Olá, ${firstName}` : current.label;
  titleRef.current = title;

  return <main className={`shell${drawer ? ' is-drawer-open' : ''}`}>
    <aside className="sidebar" aria-label="Menu do painel">
      <div className="sidebar-top">
        <Link className="brand" href="/painel"><span className="brand-mark"><Icon name="sparkle" size={18} /></span><span>feastly<span className="brand-dot">.</span></span></Link>
        <button className="sidebar-close" type="button" onClick={() => setDrawer(false)} aria-label="Fechar menu"><Icon name="x" size={20} /></button>
      </div>
      <nav className="side-nav">
        {menu.map((item, index) => {
          const isActive = current?.href === item.href;
          const expanded = Boolean(item.children?.length) && pathname.startsWith(item.href);
          return <div className="nav-group" key={item.href}>
            <Link className={`nav-item${isActive ? ' active' : ''}`} href={item.href} style={{ '--i': index } as React.CSSProperties} aria-current={isActive ? 'page' : undefined}><Icon name={item.icon} size={19} />{item.label}{item.children?.length ? <Icon name="chevron-down" size={16} className={`nav-caret${expanded ? ' is-open' : ''}`} /> : null}</Link>
            {expanded && item.children && <div className="side-subnav">
              {item.children.map((child) => <Link key={child.href} className={`nav-subitem${pathname === child.href ? ' active' : ''}`} href={child.href} aria-current={pathname === child.href ? 'page' : undefined}>{child.label}</Link>)}
            </div>}
          </div>;
        })}
      </nav>
      <div className="side-user">
        <span className="side-avatar" aria-hidden="true">{firstName.charAt(0).toLocaleUpperCase('pt-BR')}</span>
        <div><strong>{user.name}</strong><small>{ROLE_LABELS[user.role] ?? user.role}</small></div>
        <button type="button" onClick={logout} disabled={busy} aria-label="Sair" title="Sair"><Icon name="logout" size={18} /></button>
      </div>
    </aside>
    <button className="sidebar-scrim" type="button" aria-label="Fechar menu" tabIndex={drawer ? 0 : -1} onClick={() => setDrawer(false)} />

    <section className="content">
      <header className="topbar">
        <button className="topbar-menu" type="button" onClick={() => setDrawer(true)} aria-label="Abrir menu" aria-expanded={drawer}><Icon name="menu" size={20} /></button>
        <h1 key={title}>{title}</h1>
        <div className="top-actions"><span className={`live-status ${connection}`} title={syncedAt ? `Sincronizado às ${syncedAt}` : ''}>{connection === 'online' ? <><span className="m-live-dot" /><span className="live-label">{'ao vivo'}</span></> : <><span className="m-live-dot is-off" /><span className="live-label">{'sem conexão'}</span></>}</span><ThemeToggle /><NotificationsBell onOpenOrder={(orderId) => router.push(`/painel/pedidos?order=${orderId}`)} /></div>
      </header>
      {banner && pathname !== banner.href && <div className={`notice subscription-banner is-${banner.tone}`} role={banner.tone === 'danger' ? 'alert' : 'status'}>
        <span>{banner.text}</span>
        {banner.href && <Link className="text-button" href={banner.href}>{banner.action}</Link>}
      </div>}
      {newOrderNotice && <div className="notice alert" role="alert"><span className="notice-icon"><Icon name="bell" size={18} /></span><span>{newOrderNotice}</span><button className="text-button" onClick={() => setNewOrderNotice('')}>{'Dispensar'}</button></div>}
      {message && <div className="notice" role="status" key={message}>{message}</div>}
      <div className="painel-page" key={pathname}>{children}</div>
    </section>
  </main>;
}
