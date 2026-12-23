'use client';

import AdminGate from '../admin-gate';
import ContentPanel from '../conteudo-panel';

export default function ConteudoPage() {
  return <AdminGate href="/painel/conteudo"><ContentPanel /></AdminGate>;
}
