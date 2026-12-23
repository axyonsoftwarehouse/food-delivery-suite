'use client';

import AdminGate from '../admin-gate';
import FinancePanel from '../finance-panel';
import RestaurantFinancePanel from '../restaurant-finance-panel';
import { Empty } from '../kit';
import { canOpenStorePage } from '../store-access';
import { useApp } from '../../app-context';

export default function FinanceiroPage() {
  const { user, permissions, modules } = useApp();
  if (!user) return null;
  if (user.role === 'admin') return <AdminGate href="/painel/financeiro"><FinancePanel /></AdminGate>;
  if (user.role === 'restaurant' && !canOpenStorePage('/painel/financeiro', permissions)) {
    return <section className="pr-card"><Empty icon="lock">Você não tem permissão para ver o financeiro.</Empty></section>;
  }
  if (user.role === 'restaurant') return modules.includes('finance') ? <RestaurantFinancePanel /> : <section className="pr-card"><Empty icon="wallet">Módulo financeiro não habilitado para esta loja.</Empty></section>;
  return <section className="pr-card"><Empty icon="wallet">Financeiro disponível para administração e restaurante.</Empty></section>;
}
