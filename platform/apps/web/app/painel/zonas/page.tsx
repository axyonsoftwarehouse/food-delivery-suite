'use client';

import AdminGate from '../admin-gate';
import AdminZonesPanel from '../admin-zones-panel';

export default function ZonasPage() {
  return <AdminGate href="/painel/zonas"><AdminZonesPanel /></AdminGate>;
}
