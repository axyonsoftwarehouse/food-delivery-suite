package com.foodie.api.restaurant;

import com.foodie.api.auth.User;

/**
 * Regra de qual loja o cliente vê e onde ele pode pedir (checklist A6, 09/12/2026): ativa, com o cadastro
 * aprovado pelo admin ({@code approval}, 24/12/2026; loja nova nasce aprovada) e sem a assinatura mais
 * recente {@code expired} ou {@code cancelled} (24/12/2026). Em atraso ({@code suspended}) a loja ainda
 * vende; o aviso fica no painel. Uma loja pode ter mais de uma linha em {@code restaurant_subscriptions}, e
 * vale a de maior id, o mesmo critério das telas do admin e do suporte: por isso trocar de plano, que cancela
 * a linha antiga, não bloqueia. Loja sem assinatura continua vendendo.
 * Pedidos já feitos não mudam: o filtro vale para o que o cliente vê e para pedidos novos.
 */
public final class RestaurantVisibility {
    /** Filtro SQL sobre a loja com alias {@code r}. */
    public static final String SELLING = "(r.active = TRUE AND r.approval = 'approved' AND NOT EXISTS (SELECT 1 FROM restaurant_subscriptions rs_block"
        + " WHERE rs_block.restaurant_id = r.id AND rs_block.status IN ('expired', 'cancelled')"
        + " AND rs_block.id = (SELECT MAX(rs_last.id) FROM restaurant_subscriptions rs_last WHERE rs_last.restaurant_id = r.id)))";

    private RestaurantVisibility() {}

    /**
     * Filtro SQL (alias {@code r}) das lojas que o painel lista para quem está logado. Com a assinatura
     * expirada ou cancelada, ou o cadastro não aprovado, a loja continua se vendo e o administrador continua podendo configurá-la; para os demais
     * vale {@link #SELLING}. Só serve para leitura: pedido novo é sempre barrado por {@link #SELLING}.
     */
    public static String visibleTo(User viewer) {
        if (viewer == null) return SELLING;
        if ("admin".equals(viewer.role())) return "r.active = TRUE";
        boolean staff = "restaurant".equals(viewer.role()) || "kitchen".equals(viewer.role());
        if (!staff || viewer.restaurantId() == null) return SELLING;
        return "(" + SELLING + " OR (r.active = TRUE AND r.id = " + viewer.restaurantId().longValue() + "))";
    }
}
