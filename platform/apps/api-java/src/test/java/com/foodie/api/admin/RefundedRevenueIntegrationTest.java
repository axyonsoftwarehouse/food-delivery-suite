package com.foodie.api.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.foodie.api.auth.AuthService;
import com.foodie.api.auth.User;
import com.foodie.api.permissions.PermissionService;
import com.foodie.api.restaurant.RestaurantFinanceController;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.GeneratedKeyHolder;

/**
 * O estorno devolve o dinheiro ao cliente: o pedido entregue continua contado, mas sai do faturamento e do
 * ticket médio. Aqui há um pedido pago de R$ 30,00 e um estornado de R$ 50,00 no mesmo dia. As datas são de
 * 2032 para não misturar com os pedidos de outros testes nos totais da administração.
 */
@EnabledIfEnvironmentVariable(named = "FOODIE_INTEGRATION_DB", matches = "1")
class RefundedRevenueIntegrationTest {
    private static final String NOON_UTC = "2032-03-10 15:00:00";
    private static final String DAY = "2032-03-10";

    private JdbcTemplate jdbc;
    private long storeId;
    private long customerId;
    private long zoneId;
    private long productId;
    private String email;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(new DriverManagerDataSource("jdbc:mariadb://127.0.0.1:3308/foodie_platform",
            "foodie", Objects.requireNonNull(System.getenv("DB_PASSWORD"))));
        String suffix = UUID.randomUUID().toString();
        email = "estorno-" + suffix + "@demo.local";
        storeId = insert("INSERT INTO restaurants (name, slug, timezone) VALUES ('Estorno', ?, 'America/Sao_Paulo')", "estorno-" + suffix);
        customerId = insert("INSERT INTO users (name, email, password_hash, role, created_at) VALUES ('Cliente do estorno', ?, 'hash', 'customer', ?)", email, NOON_UTC);
        zoneId = insert("INSERT INTO zones (name, neighborhood_key, slug, city, city_key, state) VALUES ('Estorno', ?, ?, 'Fortaleza', 'fortaleza', 'CE')", suffix, "estorno-" + suffix);
        long categoryId = insert("INSERT INTO categories (restaurant_id, name) VALUES (?, 'Pratos')", storeId);
        productId = insert("INSERT INTO products (restaurant_id, category_id, name, description, price_cents, allergens, nutrition) VALUES (?, ?, 'Prato', '', 3000, '', '')", storeId, categoryId);
        order(3000, "paid");
        order(5000, "refunded");
    }

    @AfterEach
    void cleanUp() {
        if (jdbc == null || storeId == 0) return;
        jdbc.update("DELETE FROM order_payments WHERE order_id IN (SELECT id FROM orders WHERE restaurant_id = ?)", storeId);
        jdbc.update("DELETE FROM order_items WHERE order_id IN (SELECT id FROM orders WHERE restaurant_id = ?)", storeId);
        jdbc.update("DELETE FROM orders WHERE restaurant_id = ?", storeId);
        jdbc.update("DELETE FROM products WHERE restaurant_id = ?", storeId);
        jdbc.update("DELETE FROM categories WHERE restaurant_id = ?", storeId);
        jdbc.update("DELETE FROM zones WHERE id = ?", zoneId);
        jdbc.update("DELETE FROM users WHERE id = ?", customerId);
        jdbc.update("DELETE FROM restaurants WHERE id = ?", storeId);
    }

    @Test
    void diarioDaLoja() {
        AuthService auth = mock(AuthService.class);
        when(auth.requireUser(any(), any(String[].class))).thenReturn(new User(1, "Dono", "dono@demo.local", "restaurant", storeId));
        RestaurantFinanceController store = new RestaurantFinanceController(auth, mock(PermissionService.class), mock(ModuleAccessService.class), jdbc);
        assertRevenue(store.dailyReport("s", DAY, DAY), "orders", "revenue_cents");
    }

    @Test
    void relatoriosDaAdministracao() {
        ReportsService reports = new ReportsService(jdbc);
        assertRevenue(reports.daily(DAY, DAY), "orders", "revenue_cents");
        assertRevenue(reports.restaurants(DAY, DAY, 5), "orders", "revenue_cents");
        assertRevenue(reports.zones(DAY, DAY, 5), "orders", "revenue_cents");
        assertRevenue(List.of(map(reports.orders(DAY, DAY).get("totals"))), "count", "revenue_cents");
        assertThat(reports.reportCsv("restaurants", DAY, DAY)).contains("Estorno,2,30.00");
    }

    @Test
    void indicadoresETicketMedio() {
        Map<String, Object> summary = new DashboardService(jdbc).summary(DAY, DAY, null);
        assertThat(map(summary.get("cards"))).containsEntry("completed", 2L).containsEntry("revenueCents", 3000L).containsEntry("averageTicketCents", 3000L);
        assertRevenue(rows(summary.get("byDay")), "orders", "revenueCents");
        assertRevenue(rows(summary.get("topRestaurants")), "orders", "revenue");
        assertRevenue(rows(summary.get("topZones")), "orders", "revenue");
        assertRevenue(rows(summary.get("topProducts")), "quantity", "revenue");
        assertRevenue(rows(summary.get("topCustomers")), "orders", "spend");
    }

    @Test
    void saudeDasLojas() {
        TenantHealthController health = new TenantHealthController(mock(AuthService.class), mock(AdminPermissionService.class), jdbc);
        Map<String, Object> tenant = rows(health.health("s", DAY, DAY).get("tenants")).stream()
            .filter(row -> row.get("id").equals(storeId)).findFirst().orElseThrow();
        assertThat(tenant).containsEntry("orders", 2L).containsEntry("gmvCents", 3000L).containsEntry("averageTicketCents", 3000L);
    }

    @Test
    void gastoDoCliente() {
        CustomerRepository customers = new CustomerRepository(jdbc);
        assertRevenue(customers.list(email, null, 5), "orders", "spend_cents");
        assertRevenue(List.of(customers.find(customerId).orElseThrow()), "orders", "spend_cents");
    }

    private static void assertRevenue(List<Map<String, Object>> rows, String countKey, String revenueKey) {
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(((Number) row.get(countKey)).longValue()).isEqualTo(2L);
            assertThat(((Number) row.get(revenueKey)).longValue()).isEqualTo(3000L);
        });
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Object value) {
        return (List<Map<String, Object>>) value;
    }

    private void order(int cents, String payment) {
        long id = insert("INSERT INTO orders (customer_id, restaurant_id, zone_id, status, total_cents, delivery_address_text, created_at) VALUES (?, ?, ?, 'delivered', ?, 'Rua A, 1', ?)",
            customerId, storeId, zoneId, cents, NOON_UTC);
        insert("INSERT INTO order_payments (order_id, method, status, amount_due_cents, created_at) VALUES (?, 'cash', ?, ?, ?)", id, payment, cents, NOON_UTC);
        insert("INSERT INTO order_items (order_id, product_id, name, quantity, unit_price_cents) VALUES (?, ?, 'Prato', 1, ?)", id, productId, cents);
    }

    private long insert(String sql, Object... args) {
        var keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
            return statement;
        }, keys);
        return Objects.requireNonNull(keys.getKey()).longValue();
    }
}
