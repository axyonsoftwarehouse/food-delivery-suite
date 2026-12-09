package com.foodie.api.restaurant;

/**
 * Regra de qual loja o cliente vê e onde ele pode pedir (checklist A6, 09/12/2026): ativa pelo admin e
 * sem a assinatura mais recente {@code expired}. Em atraso ({@code suspended}) a loja ainda vende; o
 * aviso fica no painel. Uma loja pode ter mais de uma linha em {@code restaurant_subscriptions}, e vale a
 * de maior id, o mesmo critério das telas do admin e do suporte. Loja sem assinatura continua vendendo.
 * Pedidos já feitos não mudam: o filtro vale para o que o cliente vê e para pedidos novos.
 */
public final class RestaurantVisibility {
    /** Filtro SQL sobre a loja com alias {@code r}. */
    public static final String SELLING = "(r.active = TRUE AND NOT EXISTS (SELECT 1 FROM restaurant_subscriptions rs_block"
        + " WHERE rs_block.restaurant_id = r.id AND rs_block.status = 'expired'"
        + " AND rs_block.id = (SELECT MAX(rs_last.id) FROM restaurant_subscriptions rs_last WHERE rs_last.restaurant_id = r.id)))";

    private RestaurantVisibility() {}
}
