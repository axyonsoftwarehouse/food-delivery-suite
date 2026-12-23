'use client';

import Link from 'next/link';
import RestaurantHours from '../../RestaurantHours';
import { useApp } from '../../app-context';
import { Empty } from '../kit';
import { canOpenStorePage } from '../store-access';

export default function HorariosPage() {
  const { user, permissions, setMessage } = useApp();
  if (!user) return null;
  if (user.role === 'admin') {
    return <section className="pr-card"><Empty icon="clock">Os horários das lojas são editados pelo <Link href="/painel/suporte">Suporte</Link>.</Empty></section>;
  }
  if (user.role !== 'restaurant') {
    return <section className="pr-card"><Empty icon="clock">Horários disponíveis para o restaurante.</Empty></section>;
  }
  if (!canOpenStorePage('/painel/horarios', permissions)) {
    return <section className="pr-card"><Empty icon="lock">Você não tem permissão para gerenciar os horários.</Empty></section>;
  }
  return <RestaurantHours mode="restaurant" onMessage={setMessage} />;
}
