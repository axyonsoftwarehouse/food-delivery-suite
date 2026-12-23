'use client';

import InventoryPanel from '../inventory-panel';
import { useApp } from '../../app-context';
import { Empty } from '../kit';
import { canOpenStorePage } from '../store-access';

export default function EstoquePage() {
  const { user, permissions, modules } = useApp();
  if (!user || user.role !== 'restaurant') {
    return <section className="pr-card"><Empty icon="box">Estoque disponível para o restaurante.</Empty></section>;
  }
  if (!canOpenStorePage('/painel/estoque', permissions)) {
    return <section className="pr-card"><Empty icon="lock">Você não tem permissão para gerenciar o estoque.</Empty></section>;
  }
  if (!modules.includes('inventory')) return <section className="pr-card"><Empty icon="box">Módulo de estoque não habilitado para esta loja.</Empty></section>;
  return <InventoryPanel />;
}
