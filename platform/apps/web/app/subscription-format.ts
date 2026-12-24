export type SubscriptionCharge = {
  id: number;
  subscription_id?: number;
  method: string;
  amount_cents: number;
  status: string;
  raw_status?: string | null;
  period_start: string | null;
  period_end: string | null;
  paid_at?: string | null;
  expires_at?: string | null;
  created_at?: string | null;
  qr_code?: string | null;
  qr_code_base64?: string | null;
  ticket_url?: string | null;
  challenge_url?: string | null;
};

type BadgeTone = 'brand' | 'warning' | 'danger' | 'info' | 'neutral';

const SUBSCRIPTION_STATUS: Record<string, { label: string; tone: BadgeTone }> = {
  trial: { label: 'Em teste', tone: 'info' },
  active: { label: 'Ativa', tone: 'brand' },
  suspended: { label: 'Em atraso', tone: 'warning' },
  expired: { label: 'Expirada', tone: 'danger' },
  cancelled: { label: 'Cancelada', tone: 'danger' },
  paused: { label: 'Pausada', tone: 'warning' },
};

const CHARGE_STATUS: Record<string, { label: string; tone: BadgeTone }> = {
  pending: { label: 'Aguardando pagamento', tone: 'warning' },
  paid: { label: 'Paga', tone: 'brand' },
  expired: { label: 'Expirada', tone: 'neutral' },
  cancelled: { label: 'Cancelada', tone: 'neutral' },
  refunded: { label: 'Estornada', tone: 'info' },
  failed: { label: 'Falhou', tone: 'danger' },
};

const METHODS: Record<string, string> = { pix: 'Pix', card: 'Cartão' };

export function subscriptionStatus(status: string | null | undefined) {
  return status ? SUBSCRIPTION_STATUS[status] ?? { label: status, tone: 'neutral' as BadgeTone } : null;
}

/** A loja que o painel mostra, mas que não vende (assinatura expirada ou cancelada, ou cadastro não aprovado): `selling` vem de `/catalog`. */
export function isStoreBlocked(stores: { id: number; selling?: boolean }[], storeId: number | null | undefined) {
  return stores.some((store) => store.id === storeId && store.selling === false);
}

/** Selo da loja nas telas do administrador. Bloqueada pela assinatura ou pelo cadastro, ela não vende em horário nenhum. */
export function storeStatus(store: { subscriptionStatus: string | null; open: boolean; paused?: boolean; approval?: string | null }): { label: string; tone: BadgeTone } {
  if (approvalText(store.approval) || blockedText(store.subscriptionStatus)) return { label: 'Bloqueada', tone: 'danger' };
  if (store.paused) return { label: 'Pausada', tone: 'warning' };
  return store.open ? { label: 'Aberta', tone: 'brand' } : { label: 'Fechada', tone: 'neutral' };
}

/** Situações em que a cobrança automática continua rodando na API (`SubscriptionRenewalRunner`). */
export const CHARGEABLE = ['trial', 'active', 'suspended'];

export function nextChargeDay(status: string, nextChargeAt: string | null | undefined) {
  return CHARGEABLE.includes(status) ? day(nextChargeAt) : '—';
}

/** Rodapé do cartão do plano quando não há cobrança em aberto. */
export function idleChargeText(status: string) {
  return CHARGEABLE.includes(status)
    ? 'Nenhuma cobrança em aberto. A próxima é gerada automaticamente antes do vencimento.'
    : 'Nenhuma cobrança em aberto e nenhuma nova será gerada. Para voltar a vender, fale com o suporte Feastly.';
}

const BLOCKED_REASON: Record<string, string> = { expired: 'A assinatura expirou', cancelled: 'A assinatura foi cancelada' };

/** O aviso da loja que a API tirou da venda por causa da assinatura (`RestaurantVisibility`); `null` se ela vende. */
export function blockedText(status: string | null | undefined) {
  const reason = status ? BLOCKED_REASON[status] : undefined;
  return reason
    ? `${reason}: a loja não aparece para os clientes e não recebe pedidos novos. Fale com o suporte Feastly para reativar o plano.`
    : null;
}

const NOT_APPROVED: Record<string, string> = { pending: 'O cadastro da loja está em análise', denied: 'O cadastro da loja foi recusado' };

/** O aviso da loja que não vende porque o administrador ainda não aprovou, ou recusou, o cadastro; `null` se aprovada. */
export function approvalText(approval: string | null | undefined) {
  const reason = approval ? NOT_APPROVED[approval] : undefined;
  return reason ? `${reason}: ela não aparece para os clientes e não recebe pedidos novos. Fale com o suporte Feastly.` : null;
}

/**
 * O administrador pode reativar a assinatura parada. A cancelada, só se for a mais recente da loja: trocar
 * de plano também cancela a antiga, e reativá-la deixaria a loja com duas cobranças.
 */
export function canReactivate(rows: { id: number; restaurant_id: number }[], row: { id: number; restaurant_id: number; status: string }) {
  if (row.status !== 'cancelled') return ['expired', 'suspended'].includes(row.status);
  return !rows.some((other) => other.restaurant_id === row.restaurant_id && other.id > row.id);
}

/** Só a assinatura que ainda mantém a loja vendendo pode ser cancelada; a expirada e a cancelada já bloqueiam. */
export function canCancel(status: string) {
  return ['trial', 'active', 'suspended'].includes(status);
}

/**
 * O que o formulário de aprovação mostra: a situação atual da loja, ou a que o administrador escolheu para ela.
 * A escolha guarda a loja, para não ir junto quando o administrador troca de loja.
 */
export function approvalChoice(stores: { id: number; approval?: string }[], selectedId: string, draft: { id: number; approval: string } | null) {
  const store = stores.find((item) => item.id === Number(selectedId)) ?? stores[0];
  const current = store?.approval ?? '';
  const approval = store && draft?.id === store.id ? draft.approval : current;
  return { id: store?.id ?? 0, approval, changed: approval !== current };
}

export type SubscriptionBanner = { tone: 'warning' | 'danger'; text: string; href?: string; action?: string };

/**
 * Faixa no topo do painel da loja (checklist A6): em atraso a loja ainda vende, mas é avisada; expirada
 * ou cancelada, ela some para os clientes e não recebe pedidos novos (`RestaurantVisibility` na API). O
 * cadastro não aprovado vem antes: pagar a assinatura não põe a loja no ar.
 */
export function subscriptionBanner(status: string | null | undefined, approval?: string | null): SubscriptionBanner | null {
  const notApproved = approvalText(approval);
  if (notApproved) return { tone: 'danger', text: notApproved };
  if (status === 'suspended') return {
    tone: 'warning',
    text: 'A assinatura está em atraso. Pague a cobrança em aberto para a loja continuar aparecendo para os clientes.',
    href: '/painel/assinatura',
    action: 'Pagar agora',
  };
  const blocked = blockedText(status);
  return blocked ? { tone: 'danger', text: blocked, href: '/painel/assinatura', action: 'Ver assinatura' } : null;
}

export function chargeStatus(status: string | null | undefined) {
  return status ? CHARGE_STATUS[status] ?? { label: status, tone: 'neutral' as BadgeTone } : null;
}

export function methodLabel(method: string | null | undefined) {
  return method ? METHODS[method] ?? method : '—';
}

export function day(value: string | null | undefined) {
  return value ? new Date(value).toLocaleDateString('pt-BR') : '—';
}

export function dateTime(value: string | null | undefined) {
  return value ? new Date(value).toLocaleString('pt-BR') : '—';
}

export function period(start: string | null | undefined, end: string | null | undefined) {
  if (!start && !end) return '—';
  return `${day(start)} a ${day(end)}`;
}

export function hasPix(charge: SubscriptionCharge | null | undefined) {
  return Boolean(charge && (charge.qr_code || charge.qr_code_base64 || charge.ticket_url));
}

export function daysUntil(value: string | null | undefined) {
  if (!value) return null;
  const diff = new Date(value).getTime() - Date.now();
  return Math.max(0, Math.ceil(diff / 86_400_000));
}

export function badgeClass(tone: BadgeTone) {
  return tone === 'neutral' ? 'pr-badge' : `pr-badge is-${tone}`;
}

// Mesmos domínios reservados que a API recusa (`OnlinePaymentService.emailValido`).
const RESERVED_TLDS = new Set(['local', 'localhost', 'test', 'invalid', 'example', 'internal', 'lan', 'home']);

/**
 * E-mail para começar preenchido no "E-mail do titular". O Mercado Pago recusa endereços de demonstração
 * (`@demo.local`): em vez de mostrar um valor que vai dar erro, o campo vem vazio.
 */
export function deliverableEmail(email: string | null | undefined) {
  const value = (email ?? '').trim();
  const [local, domain, ...rest] = value.split('@');
  if (!local || !domain || rest.length) return '';
  const host = domain.toLowerCase();
  if (!host.includes('.') || host.startsWith('.') || host.endsWith('.')) return '';
  return RESERVED_TLDS.has(host.slice(host.lastIndexOf('.') + 1)) ? '' : value;
}
