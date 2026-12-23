'use client';

import AdminGate from '../admin-gate';
import CustomersPanel from '../customers-panel';

export default function ClientesPage() {
  return <AdminGate href="/painel/clientes"><CustomersPanel /></AdminGate>;
}
