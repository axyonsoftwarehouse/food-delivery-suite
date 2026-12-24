/**
 * Dias sem hora (colunas DATE e relatórios por dia chegam como "2026-12-23").
 * `new Date('2026-12-23')` é meia-noite em UTC, que no Brasil ainda é a noite do dia 22: por isso
 * o dia é escrito a partir do texto, sem passar por fuso.
 */
export function dayLabel(value: string) {
  const [year, month, day] = value.split('-');
  return `${day}/${month}/${year}`;
}

/** O dia de hoje no relógio de quem usa a tela; `toISOString()` já dá o dia seguinte depois das 21h. */
export function localToday(now = new Date()) {
  const pad = (part: number) => String(part).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

/** O dia de `days` dias atrás (0 é hoje), para os filtros de período: a API conta cada dia no fuso local, não em UTC. */
export function localDaysAgo(days: number, now = new Date()) {
  return localToday(new Date(now.getFullYear(), now.getMonth(), now.getDate() - days));
}
