'use client';

import type { ReactNode } from 'react';
import { useApp } from '../app-context';
import { canOpenAdminPage } from './admin-access';
import { Empty } from './kit';

/** Só monta a tela da administração para quem pode abri-la: sem isto ela carregava, recebia 403 e parecia vazia. */
export default function AdminGate({ href, children }: { href: string; children: ReactNode }) {
  const { user, permissions } = useApp();
  if (!user) return null;
  if (user.role !== 'admin') return <section className="pr-card"><Empty icon="lock">Disponível para a administração.</Empty></section>;
  if (!canOpenAdminPage(href, permissions)) return <section className="pr-card"><Empty icon="lock">Você não tem permissão para abrir esta tela.</Empty></section>;
  return <>{children}</>;
}
