package com.foodie.api.admin;

/** O que conta como faturamento nos relatórios da loja e da administração. */
public final class Revenue {
    private Revenue() {}

    /**
     * Condição SQL do pedido que é faturamento: concluído e sem estorno, porque o estorno devolve o dinheiro ao
     * cliente. {@code orders} é o nome ou o apelido da tabela de pedidos na consulta.
     */
    public static String counts(String orders) {
        return "(" + orders + ".status IN ('delivered','completed','served') AND NOT EXISTS "
            + "(SELECT 1 FROM order_payments refund WHERE refund.order_id = " + orders + ".id AND refund.status = 'refunded'))";
    }
}
