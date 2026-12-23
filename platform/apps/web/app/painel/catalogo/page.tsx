'use client';

import Link from 'next/link';
import CatalogManager from '../../CatalogManager';
import { useApp } from '../../app-context';
import { Empty } from '../kit';
import { canOpenStorePage } from '../store-access';

export default function CatalogoPage() {
  const { user, permissions, setMessage, refresh } = useApp();
  if (!user) return null;
  if (user.role === 'admin') {
    return <section className="panel"><div className="empty-state">O cardápio das lojas é editado pelo <Link href="/painel/suporte">Suporte</Link>.</div></section>;
  }
  if (user.role !== 'restaurant') {
    return <section className="panel"><div className="empty-state">Catálogo disponível para o restaurante.</div></section>;
  }
  if (!canOpenStorePage('/painel/catalogo', permissions)) {
    return <section className="pr-card"><Empty icon="lock">Você não tem permissão para gerenciar o catálogo.</Empty></section>;
  }
  return <CatalogManager mode="restaurant" onMessage={setMessage} onChanged={() => { void refresh(); }} />;
}
