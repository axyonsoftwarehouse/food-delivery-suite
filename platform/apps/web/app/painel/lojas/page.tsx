'use client';

import AdminGate from '../admin-gate';
import TenantHealthPanel from '../tenant-health-panel';

export default function LojasPage() {
  return <AdminGate href="/painel/lojas"><TenantHealthPanel /></AdminGate>;
}
