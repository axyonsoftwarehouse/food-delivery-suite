package com.foodie.api.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.foodie.api.auth.AuthService;
import com.foodie.api.auth.User;
import com.foodie.api.finance.LedgerRepository;
import com.foodie.api.orders.PaymentService;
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
 * O banco grava em UTC: o pedido das 21h30 de 10/03 em Brasília fica como 00h30 de 11/03. Os relatórios
 * têm de contá-lo no dia 10, que é o dia de quem vendeu. As datas são de 2031 para não misturar com os
 * pedidos de outros testes nos totais da administração.
 */
@EnabledIfEnvironmentVariable(named = "FOODIE_INTEGRATION_DB", matches = "1")
class ReportDayIntegrationTest {
    private static final String NIGHT_UTC = "2031-03-11 00:30:00";
    private static final String LOCAL_DAY = "2031-03-10";
    private static final String NEXT_DAY = "2031-03-11";

    private JdbcTemplate jdbc;
    private RestaurantFinanceController store;
    private long storeId;
    private long customerId;
    private long orderId;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(new DriverManagerDataSource("jdbc:mariadb://127.0.0.1:3308/foodie_platform",
            "foodie", Objects.requireNonNull(System.getenv("DB_PASSWORD"))));
        String suffix = UUID.randomUUID().toString();
        storeId = insert("INSERT INTO restaurants (name, slug, timezone) VALUES ('Dia do relatório', ?, 'America/Sao_Paulo')", "dia-" + suffix);
        customerId = insert("INSERT INTO users (name, email, password_hash, role, created_at) VALUES ('Cliente da noite', ?, 'hash', 'customer', ?)",
            "dia-" + suffix + "@demo.local", NIGHT_UTC);
        orderId = insert("INSERT INTO orders (customer_id, restaurant_id, status, total_cents, delivery_address_text, created_at) VALUES (?, ?, 'delivered', 3000, 'Rua A, 1', ?)",
            customerId, storeId, NIGHT_UTC);
        insert("INSERT INTO order_payments (order_id, method, status, amount_due_cents, created_at) VALUES (?, 'cash', 'paid', 3000, ?)", orderId, NIGHT_UTC);
        insert("INSERT INTO ledger_entries (party, order_id, kind, amount_cents, description, created_at) VALUES ('admin', ?, 'sale', 3000, '', ?)", orderId, NIGHT_UTC);

        AuthService auth = mock(AuthService.class);
        when(auth.requireUser(any(), any(String[].class))).thenReturn(new User(1, "Dono", "dono@demo.local", "restaurant", storeId));
        store = new RestaurantFinanceController(auth, mock(PermissionService.class), mock(ModuleAccessService.class), jdbc);
    }

    @AfterEach
    void cleanUp() {
        if (jdbc == null || storeId == 0) return;
        jdbc.update("DELETE FROM ledger_entries WHERE order_id = ?", orderId);
        jdbc.update("DELETE FROM order_payments WHERE order_id = ?", orderId);
        jdbc.update("DELETE FROM orders WHERE restaurant_id = ?", storeId);
        jdbc.update("DELETE FROM users WHERE id = ?", customerId);
        jdbc.update("DELETE FROM restaurants WHERE id = ?", storeId);
    }

    @Test
    void lojaContaOPedidoDaNoiteNoDiaDela() {
        assertThat(store.dailyReport("s", LOCAL_DAY, LOCAL_DAY)).singleElement()
            .satisfies(row -> assertThat(String.valueOf(row.get("day"))).isEqualTo(LOCAL_DAY));
        assertThat(store.dailyReport("s", NEXT_DAY, NEXT_DAY)).isEmpty();
        assertThat(buckets(store.earnings("s", "day", LOCAL_DAY, NEXT_DAY))).extracting(row -> row.get("period")).containsExactly(LOCAL_DAY);
        assertThat(store.summary("s", LOCAL_DAY, LOCAL_DAY)).containsEntry("orders", 1L);
        assertThat(store.summary("s", NEXT_DAY, NEXT_DAY)).containsEntry("orders", 0L);
    }

    @Test
    void diarioDaAdministracaoContaOPedidoDaNoiteNoDiaLocal() {
        ReportsService reports = new ReportsService(jdbc);
        assertThat(reports.daily(LOCAL_DAY, NEXT_DAY)).singleElement()
            .satisfies(row -> assertThat(String.valueOf(row.get("day"))).isEqualTo(LOCAL_DAY));
    }

    @Test
    void ganhosDaAdministracaoContamOPedidoDaNoiteNoDiaLocal() {
        ReportsService reports = new ReportsService(jdbc);
        assertThat(buckets(reports.earnings("admin", "day", LOCAL_DAY, NEXT_DAY))).extracting(row -> row.get("period")).containsExactly(LOCAL_DAY);
    }

    @Test
    @SuppressWarnings("unchecked")
    void indicadoresContamPedidoReceitaEClienteNoDiaLocal() {
        Map<String, Object> summary = new DashboardService(jdbc).summary(LOCAL_DAY, LOCAL_DAY, null);
        assertThat((Map<String, Object>) summary.get("cards")).containsEntry("orders", 1L).containsEntry("newCustomers", 1L).containsEntry("revenueCents", 3000L);
        assertThat((List<Map<String, Object>>) summary.get("byDay")).singleElement()
            .satisfies(day -> assertThat(day).containsEntry("orders", 1L).containsEntry("revenueCents", 3000L).containsEntry("newUsers", 1L));
    }

    @Test
    void demaisTotaisDaAdministracaoUsamOMesmoDia() {
        ReportsService reports = new ReportsService(jdbc);
        assertThat(count(reports.orders(LOCAL_DAY, LOCAL_DAY))).isEqualTo(1);
        assertThat(count(reports.orders(NEXT_DAY, NEXT_DAY))).isZero();
        assertThat(reports.restaurants(LOCAL_DAY, LOCAL_DAY, 5)).hasSize(1);
        assertThat(reports.customers(LOCAL_DAY, LOCAL_DAY)).containsEntry("new_customers", 1L);
        assertThat(reports.reportCsv("orders", LOCAL_DAY, LOCAL_DAY)).contains(orderId + ",delivered").contains("2031-03-10 21:30:00");
        assertThat(reports.reportCsv("earnings", LOCAL_DAY, LOCAL_DAY)).contains("2031-03-10 21:30:00");

        PaymentService payments = new PaymentService(jdbc, null, null, null, null, false);
        assertThat((List<?>) payments.reconciliation(LOCAL_DAY, LOCAL_DAY).get("payments")).hasSize(1);
        assertThat((List<?>) payments.reconciliation(NEXT_DAY, NEXT_DAY).get("payments")).isEmpty();

        LedgerRepository ledger = new LedgerRepository(jdbc);
        assertThat(ledger.list("admin", null, LOCAL_DAY, LOCAL_DAY, 10)).hasSize(1);
        assertThat(ledger.list("admin", null, NEXT_DAY, null, 10)).isEmpty();
    }

    @Test
    void saudeDasLojasUsaODiaDaPlataforma() {
        AuthService auth = mock(AuthService.class);
        TenantHealthController health = new TenantHealthController(auth, mock(AdminPermissionService.class), jdbc);
        assertThat(tenantOrders(health.health("s", LOCAL_DAY, LOCAL_DAY))).isEqualTo(1L);
        assertThat(tenantOrders(health.health("s", NEXT_DAY, NEXT_DAY))).isEqualTo(0L);
    }

    /** 23h30 em Manaus já é 00h30 em Brasília: a loja vê o dia dela, e a administração, o da plataforma. */
    @Test
    void lojaDeOutroFusoVeODiaDela() {
        jdbc.update("UPDATE restaurants SET timezone = 'America/Manaus' WHERE id = ?", storeId);
        jdbc.update("UPDATE orders SET created_at = '2031-03-11 03:30:00' WHERE id = ?", orderId);
        assertThat(store.dailyReport("s", LOCAL_DAY, NEXT_DAY)).singleElement()
            .satisfies(row -> assertThat(String.valueOf(row.get("day"))).isEqualTo(LOCAL_DAY));
        assertThat(new ReportsService(jdbc).daily(LOCAL_DAY, NEXT_DAY)).singleElement()
            .satisfies(row -> assertThat(String.valueOf(row.get("day"))).isEqualTo(NEXT_DAY));
    }

    @SuppressWarnings("unchecked")
    private Object tenantOrders(Map<String, Object> health) {
        return ((List<Map<String, Object>>) health.get("tenants")).stream()
            .filter(tenant -> tenant.get("id").equals(storeId)).findFirst().orElseThrow().get("orders");
    }

    @SuppressWarnings("unchecked")
    private static long count(Map<String, Object> report) {
        return ((Number) ((Map<String, Object>) report.get("totals")).get("count")).longValue();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> buckets(Map<String, Object> earnings) {
        return (List<Map<String, Object>>) earnings.get("buckets");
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
