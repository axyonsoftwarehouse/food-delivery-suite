import { test } from 'node:test';
import assert from 'node:assert/strict';
import { approvalChoice, approvalText, blockedText, canCancel, canReactivate, chargeStatus, deliverableEmail, hasPix, idleChargeText, isStoreBlocked, methodLabel, nextChargeDay, period, storeStatus, subscriptionBanner, subscriptionStatus } from './subscription-format.ts';

test('status da assinatura tem rótulo em português e desconhecido não quebra', () => {
  assert.equal(subscriptionStatus('active')?.label, 'Ativa');
  assert.equal(subscriptionStatus('trial')?.label, 'Em teste');
  assert.equal(subscriptionStatus('suspended')?.label, 'Em atraso');
  assert.equal(subscriptionStatus('expired')?.tone, 'danger');
  assert.deepEqual(subscriptionStatus('novo-status'), { label: 'novo-status', tone: 'neutral' });
  assert.equal(subscriptionStatus(null), null);
});

test('status da cobrança distingue paga, pendente e falha', () => {
  assert.equal(chargeStatus('paid')?.label, 'Paga');
  assert.equal(chargeStatus('pending')?.tone, 'warning');
  assert.equal(chargeStatus('failed')?.tone, 'danger');
  assert.equal(chargeStatus(undefined), null);
});

test('forma de pagamento e período vazio são legíveis', () => {
  assert.equal(methodLabel('pix'), 'Pix');
  assert.equal(methodLabel('card'), 'Cartão');
  assert.equal(methodLabel(null), '—');
  assert.equal(period(null, null), '—');
});

test('Pix só aparece quando há QR ou link', () => {
  assert.equal(hasPix(null), false);
  assert.equal(hasPix({ id: 1, method: 'pix', amount_cents: 100, status: 'pending', period_start: null, period_end: null }), false);
  assert.equal(hasPix({ id: 2, method: 'pix', amount_cents: 100, status: 'pending', period_start: null, period_end: null, qr_code: '000201' }), true);
  assert.equal(hasPix({ id: 3, method: 'pix', amount_cents: 100, status: 'pending', period_start: null, period_end: null, ticket_url: 'https://mp' }), true);
});

test('e-mail inicial do titular: só o que o Mercado Pago aceita, senão vazio', () => {
  assert.equal(deliverableEmail('dono@loja.com.br'), 'dono@loja.com.br');
  assert.equal(deliverableEmail('  Dono@Loja.com.br '), 'Dono@Loja.com.br');
  assert.equal(deliverableEmail('restaurante@demo.local'), '');
  assert.equal(deliverableEmail('carga@foodie.test'), '');
  assert.equal(deliverableEmail('sem-dominio@'), '');
  assert.equal(deliverableEmail('sem-ponto@loja'), '');
  assert.equal(deliverableEmail(undefined), '');
});

test('faixa do painel avisa a assinatura em atraso e a expirada', () => {
  const suspended = subscriptionBanner('suspended');
  assert.equal(suspended?.tone, 'warning');
  assert.match(suspended!.text, /em atraso/);
  assert.equal(suspended?.href, '/painel/assinatura');
  const expired = subscriptionBanner('expired');
  assert.equal(expired?.tone, 'danger');
  assert.match(expired!.text, /não aparece para os clientes/);
  assert.equal(expired?.href, '/painel/assinatura');
});

test('assinatura cancelada bloqueia a loja e a faixa diz que foi cancelada', () => {
  const cancelled = subscriptionBanner('cancelled');
  assert.equal(cancelled?.tone, 'danger');
  assert.match(cancelled!.text, /foi cancelada/);
  assert.match(cancelled!.text, /não aparece para os clientes/);
  assert.doesNotMatch(cancelled!.text, /expirou/);
  assert.equal(cancelled?.href, '/painel/assinatura');
  assert.equal(subscriptionStatus('cancelled')?.tone, 'danger');
});

test('o aviso de bloqueio só existe para a assinatura expirada ou cancelada', () => {
  assert.match(blockedText('expired')!, /expirou/);
  assert.match(blockedText('cancelled')!, /foi cancelada/);
  for (const status of ['active', 'trial', 'suspended', null, undefined]) assert.equal(blockedText(status), null);
});

test('reativar aparece para a assinatura atual da loja, não para a que uma troca de plano cancelou', () => {
  const rows = [
    { id: 9, restaurant_id: 1, status: 'active' },
    { id: 8, restaurant_id: 2, status: 'cancelled' },
    { id: 7, restaurant_id: 1, status: 'cancelled' },
    { id: 6, restaurant_id: 3, status: 'expired' },
    { id: 5, restaurant_id: 4, status: 'suspended' },
  ];
  assert.deepEqual(rows.filter((row) => canReactivate(rows, row)).map((row) => row.id), [8, 6, 5]);
});

test('cancelar aparece só para a assinatura que ainda mantém a loja vendendo', () => {
  for (const status of ['trial', 'active', 'suspended']) assert.equal(canCancel(status), true, status);
  for (const status of ['expired', 'cancelled', 'outro']) assert.equal(canCancel(status), false, status);
});

test('faixa do painel não aparece com a assinatura em dia ou sem assinatura', () => {
  for (const status of ['active', 'trial', null, undefined]) assert.equal(subscriptionBanner(status), null);
});

test('só a loja que a API marca como fora da venda fica bloqueada', () => {
  const stores = [{ id: 1, selling: false }, { id: 2, selling: true }, { id: 3 }];
  assert.equal(isStoreBlocked(stores, 1), true);
  assert.equal(isStoreBlocked(stores, 2), false);
  assert.equal(isStoreBlocked(stores, 3), false);
  assert.equal(isStoreBlocked(stores, 9), false);
  assert.equal(isStoreBlocked([], null), false);
});

test('selo da loja: assinatura expirada ou cancelada vence pausa e horário', () => {
  assert.deepEqual(storeStatus({ subscriptionStatus: 'cancelled', open: true }), { label: 'Bloqueada', tone: 'danger' });
  assert.deepEqual(storeStatus({ subscriptionStatus: 'expired', open: true, paused: true }), { label: 'Bloqueada', tone: 'danger' });
  assert.deepEqual(storeStatus({ subscriptionStatus: 'suspended', open: true, paused: true }), { label: 'Pausada', tone: 'warning' });
  assert.deepEqual(storeStatus({ subscriptionStatus: 'active', open: true }), { label: 'Aberta', tone: 'brand' });
  assert.deepEqual(storeStatus({ subscriptionStatus: null, open: false }), { label: 'Fechada', tone: 'neutral' });
});

test('cadastro pendente ou recusado: o aviso fala do cadastro, não da assinatura', () => {
  assert.match(approvalText('pending')!, /em análise/);
  assert.match(approvalText('denied')!, /foi recusado/);
  for (const approval of ['pending', 'denied']) {
    assert.match(approvalText(approval)!, /não aparece para os clientes/);
    assert.doesNotMatch(approvalText(approval)!, /assinatura/i);
  }
  for (const approval of ['approved', null, undefined]) assert.equal(approvalText(approval), null);
});

test('a faixa do cadastro vem antes da faixa da assinatura e não leva à tela de pagamento', () => {
  const pending = subscriptionBanner('expired', 'pending');
  assert.match(pending!.text, /em análise/);
  assert.equal(pending!.tone, 'danger');
  assert.equal(pending!.href, undefined);
  assert.match(subscriptionBanner('expired', 'approved')!.text, /expirou/);
  assert.equal(subscriptionBanner('active', 'approved'), null);
});

test('selo da loja não aprovada é "Bloqueada", mesmo aberta e com a assinatura em dia', () => {
  for (const approval of ['pending', 'denied']) {
    assert.deepEqual(storeStatus({ subscriptionStatus: 'active', open: true, approval }), { label: 'Bloqueada', tone: 'danger' });
  }
  assert.deepEqual(storeStatus({ subscriptionStatus: 'active', open: true, approval: 'approved' }), { label: 'Aberta', tone: 'brand' });
});

test('o formulário de aprovação mostra a situação atual da loja escolhida', () => {
  const stores = [{ id: 7, approval: 'pending' }, { id: 5, approval: 'approved' }, { id: 6, approval: 'denied' }];
  assert.deepEqual(approvalChoice(stores, '', null), { id: 7, approval: 'pending', changed: false });
  assert.deepEqual(approvalChoice(stores, '5', null), { id: 5, approval: 'approved', changed: false });
  assert.deepEqual(approvalChoice(stores, '6', null), { id: 6, approval: 'denied', changed: false });
});

test('a situação escolhida para uma loja não passa para a outra', () => {
  const stores = [{ id: 7, approval: 'pending' }, { id: 5, approval: 'approved' }];
  const denied = { id: 7, approval: 'denied' };
  assert.deepEqual(approvalChoice(stores, '7', denied), { id: 7, approval: 'denied', changed: true });
  assert.deepEqual(approvalChoice(stores, '5', denied), { id: 5, approval: 'approved', changed: false });
});

test('sem loja ou sem a situação dela, não há o que salvar até alguém escolher', () => {
  assert.deepEqual(approvalChoice([], '', null), { id: 0, approval: '', changed: false });
  assert.deepEqual(approvalChoice([{ id: 7 }], '', null), { id: 7, approval: '', changed: false });
  assert.deepEqual(approvalChoice([{ id: 7 }], '', { id: 7, approval: 'approved' }), { id: 7, approval: 'approved', changed: true });
});

test('assinatura que não cobra mais não promete próxima cobrança', () => {
  assert.equal(nextChargeDay('expired', '2026-12-04T12:00:00Z'), '—');
  assert.equal(nextChargeDay('cancelled', '2026-12-04T12:00:00Z'), '—');
  assert.equal(nextChargeDay('active', '2026-12-04T12:00:00Z'), '04/12/2026');
  assert.match(idleChargeText('active'), /gerada automaticamente/);
  assert.match(idleChargeText('expired'), /suporte Feastly/);
  assert.doesNotMatch(idleChargeText('expired'), /gerada automaticamente/);
});
