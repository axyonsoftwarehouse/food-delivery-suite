package com.foodie.api.restaurant;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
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
        for (long id : restaurants) jdbc.update("DELETE FROM restaurants WHERE id = ?", id);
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
