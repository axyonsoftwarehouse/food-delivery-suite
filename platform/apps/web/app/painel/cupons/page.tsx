'use client';

import AdminGate from '../admin-gate';
import CouponsPanel from '../../CouponsPanel';

export default function CuponsPage() {
  return <AdminGate href="/painel/cupons"><CouponsPanel /></AdminGate>;
}
