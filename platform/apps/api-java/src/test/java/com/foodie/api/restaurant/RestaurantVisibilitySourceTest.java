package com.foodie.api.restaurant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Checklist A6 (09/12/2026): o que o cliente vê e onde ele pede passa por {@link RestaurantVisibility#SELLING},
 * que também tira a loja com a assinatura expirada. Uma consulta nova do cliente que filtre só
 * `r.active = TRUE` deixaria essa loja vender de novo, então este teste falha se o filtro solto voltar.
 */
class RestaurantVisibilitySourceTest {
    private static final Path SOURCES = Path.of("src/main/java/com/foodie/api");

    /** Caminhos do cliente: catálogo, cobertura por CEP, carrinho, pedido, vitrine, cotação de entrega e recorrência. */
    private static final List<String> CUSTOMER_FACING = List.of(
        "catalog/CatalogRepository.java",
        "catalog/PostalCoverageService.java",
        "orders/CartService.java",
        "orders/OrderService.java",
        "restaurant/StorefrontController.java",
        "routing/DeliveryController.java",
        "subscriptions/SubscriptionController.java");

    private static final Pattern BARE_ACTIVE = Pattern.compile("r\\.active\\s*=\\s*TRUE", Pattern.CASE_INSENSITIVE);
    private static final Pattern BARE_ACTIVE_COLUMN = Pattern.compile("r\\.active\\s+AS\\s+restaurant_active", Pattern.CASE_INSENSITIVE);

    @Test
    void consultasDoClienteNaoFiltramSoPelaLojaAtiva() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (String file : CUSTOMER_FACING) {
            List<String> lines = Files.readAllLines(SOURCES.resolve(file));
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (BARE_ACTIVE.matcher(line).find() || BARE_ACTIVE_COLUMN.matcher(line).find()) {
                    offenders.add(file + ":" + (i + 1) + ": " + line.strip());
                }
            }
        }
        assertEquals(List.of(), offenders, "use RestaurantVisibility.SELLING em vez de r.active = TRUE");
    }

    @Test
    void consultasDoClienteUsamARegraDaLojaVendendo() throws IOException {
        for (String file : CUSTOMER_FACING) {
            assertTrue(Files.readString(SOURCES.resolve(file)).contains("RestaurantVisibility.SELLING"),
                file + " deveria filtrar a loja por RestaurantVisibility.SELLING");
        }
    }
}
