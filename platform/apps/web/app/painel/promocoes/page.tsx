'use client';

import AdminGate from '../admin-gate';
import PromoPanel from '../promo-panel';
import RestaurantMarketingPanel from '../restaurant-marketing-panel';
import { Empty } from '../kit';
import { canOpenStorePage } from '../store-access';
import { useApp } from '../../app-context';

export default function PromocoesPage() {
  const { user, permissions, modules } = useApp();
  if (!user) return null;
  if (user.role === 'admin') return <AdminGate href="/painel/promocoes"><PromoPanel /></AdminGate>;
  if (user.role === 'restaurant' && !canOpenStorePage('/painel/promocoes', permissions)) {
    return <section className="pr-card"><Empty icon="lock">Você não tem permissão para gerenciar promoções.</Empty></section>;
  }
  if (user.role === 'restaurant') return modules.includes('marketing') ? <RestaurantMarketingPanel /> : <section className="pr-card"><Empty icon="megaphone">Módulo de marketing não habilitado para esta loja.</Empty></section>;
  return <section className="pr-card"><Empty icon="megaphone">Promoções disponíveis para administração e restaurante.</Empty></section>;
}
