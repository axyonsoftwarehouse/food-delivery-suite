'use client';

import AdminGate from '../admin-gate';
import ReportsPanel from '../reports-panel';

export default function RelatoriosPage() {
  return <AdminGate href="/painel/relatorios"><ReportsPanel /></AdminGate>;
}
