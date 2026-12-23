package com.foodie.api.restaurant;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.foodie.api.auth.User;
import com.foodie.api.catalog.CatalogRepository;
import com.foodie.api.hours.RestaurantHoursService;
import com.foodie.api.support.SupportQueryService;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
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
 * Checklist A6 (09/12/2026): no staging, as lojas com assinatura vencida continuaram abertas e vendendo.
 * A loja some para o cliente quando a assinatura MAIS RECENTE dela está `expired`; em atraso
 * (`suspended`), ainda vende.
 */
@EnabledIfEnvironmentVariable(named = "FOODIE_INTEGRATION_DB", matches = "1")
class RestaurantVisibilityIntegrationTest {
    private JdbcTemplate jdbc;
    private long packageId;
    private final List<Long> restaurants = new ArrayList<>();

    @BeforeEach
    void setUp() {
        var dataSource = new DriverManagerDataSource("jdbc:mariadb://127.0.0.1:3308/foodie_platform",
            "foodie", Objects.requireNonNull(System.getenv("DB_PASSWORD")));
        jdbc = new JdbcTemplate(dataSource);
        packageId = insert("INSERT INTO subscription_packages (name, price_cents) VALUES (?, 9900)", "Plano A6 " + UUID.randomUUID());
    }

    @AfterEach
    void cleanUp() {
        if (jdbc == null) return;
        for (long id : restaurants) {
            jdbc.update("DELETE FROM products WHERE restaurant_id = ?", id);
            jdbc.update("DELETE FROM categories WHERE restaurant_id = ?", id);
            jdbc.update("DELETE FROM restaurants WHERE id = ?", id);
        }
        jdbc.update("DELETE FROM subscription_packages WHERE id = ?", packageId);
    }

    @Test
    void lojaSemAssinaturaContinuaVendendo() {
        long store = store();
        assertEquals(List.of(store), selling(store));
    }

    @Test
    void lojaAtivaOuEmAtrasoContinuaVendendo() {
        long active = store("active");
        long suspended = store("suspended");
        assertEquals(List.of(active, suspended), selling(active, suspended));
    }

    @Test
    void lojaComAssinaturaExpiradaSomeParaOCliente() {
        long expired = store("expired");
        assertEquals(List.of(), selling(expired));
    }

    @Test
    void valeAAssinaturaMaisRecente() {
        long reactivated = store("expired", "active");
        long lapsed = store("active", "expired");
        assertEquals(List.of(reactivated), selling(reactivated, lapsed));
    }

    @Test
    void lojaDesativadaPeloAdminContinuaFora() {
        long store = store("active");
        jdbc.update("UPDATE restaurants SET active = FALSE WHERE id = ?", store);
        assertEquals(List.of(), selling(store));
    }

    @Test
    void aPropriaLojaExpiradaSeVeNoPainelMarcadaComoForaDaVenda() {
        long own = store("expired");
        long other = store("expired");
        User owner = new User(1, "Dona", "dona@loja.test", "restaurant", own);
        assertEquals(Map.of(own, false), panel(owner, own, other));
    }

    @Test
    void oAdminVeAsLojasExpiradasMarcadasEAsAtivas() {
        long expired = store("expired");
        long active = store("active");
        User admin = new User(1, "Admin", "admin@loja.test", "admin", null);
        assertEquals(Map.of(expired, false, active, true), panel(admin, expired, active));
    }

    @Test
    void oClienteContinuaSemVerALojaExpirada() {
        long expired = store("expired");
        User customer = new User(1, "Cliente", "cliente@loja.test", "customer", null);
        assertEquals(Map.of(), panel(null, expired));
        assertEquals(Map.of(), panel(customer, expired));
    }

    @Test
    void osProdutosDaLojaExpiradaAparecemSoParaEla() {
        long own = store("expired");
        long category = insert("INSERT INTO categories (restaurant_id, name) VALUES (?, 'Pratos')", own);
        long product = insert("INSERT INTO products (restaurant_id, category_id, name, description, price_cents) VALUES (?, ?, 'Prato A6', '', 1000)", own, category);
        var catalog = new CatalogRepository(jdbc, new RestaurantHoursService(jdbc));
        User owner = new User(1, "Dona", "dona@loja.test", "restaurant", own);
        assertEquals(List.of(product), idsOf(catalog.products(owner), own));
        assertEquals(List.of(category), idsOf(catalog.categories(owner), own));
        assertEquals(List.of(), idsOf(catalog.products(null), own));
        assertEquals(List.of(), idsOf(catalog.categories(null), own));
    }

    @Test
    void aBuscaDoSuporteInformaAAssinaturaExpirada() {
        long expired = store("active", "expired");
        var rows = new SupportQueryService(jdbc, new RestaurantHoursService(jdbc)).search(String.valueOf(expired), 5);
        assertEquals("expired", rows.getFirst().get("subscriptionStatus"));
    }

    /** O que `/catalog` responde a quem está no painel: id da loja → está vendendo. */
    private Map<Long, Boolean> panel(User viewer, long... ids) {
        var wanted = java.util.Arrays.stream(ids).boxed().toList();
        Map<Long, Boolean> result = new java.util.HashMap<>();
        for (Map<String, Object> row : new CatalogRepository(jdbc, new RestaurantHoursService(jdbc)).restaurants(viewer)) {
            long id = ((Number) row.get("id")).longValue();
            if (wanted.contains(id)) result.put(id, (Boolean) row.get("selling"));
        }
        return result;
    }

    private static List<Long> idsOf(List<Map<String, Object>> rows, long restaurantId) {
        return rows.stream().filter(row -> ((Number) row.get("restaurant_id")).longValue() == restaurantId)
            .map(row -> ((Number) row.get("id")).longValue()).toList();
    }

    private List<Long> selling(long... ids) {
        StringBuilder in = new StringBuilder();
        Object[] args = new Object[ids.length];
        for (int i = 0; i < ids.length; i++) {
            in.append(i == 0 ? "?" : ", ?");
            args[i] = ids[i];
        }
        return jdbc.queryForList("SELECT r.id FROM restaurants r WHERE r.id IN (" + in + ") AND " + RestaurantVisibility.SELLING
            + " ORDER BY r.id", Long.class, args);
    }

    /** Loja com as assinaturas na ordem dada (a última é a mais recente). */
    private long store(String... statuses) {
        long id = insert("INSERT INTO restaurants (name, slug) VALUES ('Loja A6', ?)", "loja-a6-" + UUID.randomUUID());
        restaurants.add(id);
        for (String status : statuses) {
            jdbc.update("INSERT INTO restaurant_subscriptions (restaurant_id, package_id, status) VALUES (?, ?, ?)", id, packageId, status);
        }
        return id;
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
