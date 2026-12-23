'use client';

import StorefrontPanel from '../storefront-panel';
import { Empty } from '../kit';
import { canOpenStorePage } from '../store-access';
import { useApp } from '../../app-context';

export default function MinhaPaginaPage() {
  const { user, permissions, modules } = useApp();
  if (!user || user.role !== 'restaurant') return <section className="pr-card"><Empty icon="store">Disponível para o restaurante.</Empty></section>;
  if (!canOpenStorePage('/painel/minha-pagina', permissions)) {
    return <section className="pr-card"><Empty icon="lock">Você não tem permissão para editar a página da loja.</Empty></section>;
  }
  if (!modules.includes('storefront')) return <section className="pr-card"><Empty icon="store">Módulo de página da loja não habilitado.</Empty></section>;
  return <StorefrontPanel />;
}
