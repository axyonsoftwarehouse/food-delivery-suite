'use client';

import AdminGate from '../admin-gate';
import OrdersPanel from '../orders-panel';
import RestaurantRefundsPanel from '../restaurant-refunds-panel';
import { useApp } from '../../app-context';
import { Empty } from '../kit';
import { canOpenStorePage } from '../store-access';

export default function PedidosPage() {
  const { user, permissions } = useApp();
  if (user?.role === 'admin') return <AdminGate href="/painel/pedidos"><OrdersPanel /></AdminGate>;
  if (user?.role === 'restaurant' && !canOpenStorePage('/painel/pedidos', permissions)) {
    return <section className="pr-card"><Empty icon="lock">Você não tem permissão para ver os pedidos.</Empty></section>;
  }
  return <><OrdersPanel />{user?.role === 'restaurant' && permissions.includes('payments.manage') && <RestaurantRefundsPanel />}</>;
}
