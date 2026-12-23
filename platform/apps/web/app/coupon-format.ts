/** Selo do cupom na lista do administrador. A API recusa o cupom vencido mesmo com `active` ligado. */
export function couponStatus(coupon: { active: boolean; expires_at: string | null }, now = Date.now()) {
  if (!coupon.active) return { label: 'inativo', usable: false };
  if (coupon.expires_at && new Date(coupon.expires_at).getTime() < now) return { label: 'vencido', usable: false };
  return { label: 'ativo', usable: true };
}
