package com.foodie.api.hours;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.foodie.api.ApiException;
import com.foodie.api.admin.AdminAuditService;
import com.foodie.api.admin.AdminPermissionService;
import com.foodie.api.admin.ModuleAccessService;
import com.foodie.api.auth.AuthService;
import com.foodie.api.auth.User;
import com.foodie.api.commerce.AdvertisementController;
import com.foodie.api.notifications.NotificationService;
import com.foodie.api.orders.CampaignService;
import com.foodie.api.orders.OrderExtrasController;
import com.foodie.api.orders.OrderService;
import com.foodie.api.permissions.PermissionService;
import com.foodie.api.restaurant.RestaurantMarketingController;
import com.foodie.api.rewards.ReferralService;
import com.foodie.api.subscriptions.RecurringOrderRunner;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

/**
 * Às 21h30 de 10/03 em Brasília já é 00h30 de 11/03 em UTC, o relógio da API e do banco. Campanha, anúncio,
 * pausa, cupom e fatura têm de seguir o dia 10. {@link #now} fixa o relógio da sessão no MariaDB, e cada teste
 * roda numa transação desfeita no fim: a API de teste, que gera recorrências no mesmo banco, não vê os dados.
 */
@EnabledIfEnvironmentVariable(named = "FOODIE_INTEGRATION_DB", matches = "1")
class LocalDayIntegrationTest {
    private static final String NIGHT_UTC = "2031-03-11 00:30:00";
    private static final String LOCAL_DAY = "2031-03-10";
    private static final String NEXT_DAY = "2031-03-11";

    private JdbcTemplate jdbc;
    private PlatformTransactionManager transactions;
    private TransactionStatus transaction;
    private String suffix;
    private long storeId;

    @BeforeEach
    void setUp() {
        var source = new DriverManagerDataSource("jdbc:mariadb://127.0.0.1:3308/foodie_platform",
            "foodie", Objects.requireNonNull(System.getenv("DB_PASSWORD")));
        jdbc = new JdbcTemplate(source);
        transactions = new DataSourceTransactionManager(source);
        transaction = transactions.getTransaction(new DefaultTransactionDefinition());
        suffix = UUID.randomUUID().toString();
        storeId = insert("INSERT INTO restaurants (name, slug, timezone) VALUES ('Dia local', ?, 'America/Sao_Paulo')", "dia-local-" + suffix);
    }

    @AfterEach
    void cleanUp() {
        if (transaction != null) transactions.rollback(transaction);
    }

    @Test
    void campanhaValeAteOFimDoUltimoDia() {
        now(NIGHT_UTC);
        campaign(LOCAL_DAY, LOCAL_DAY);
        assertThat(discount()).isNotNull();
    }

    @Test
    void campanhaNaoComecaNaVespera() {
        now(NIGHT_UTC);
        campaign(NEXT_DAY, null);
        assertThat(discount()).isNull();
    }

    @Test
    void campanhaSegueOFusoDaLoja() {
        jdbc.update("UPDATE restaurants SET timezone = 'America/Manaus' WHERE id = ?", storeId);
        campaign(null, LOCAL_DAY);
        now("2031-03-11 03:30:00");
        assertThat(discount()).as("23h30 em Manaus, já dia 11 em Brasília").isNotNull();
        now("2031-03-11 04:00:00");
        assertThat(discount()).as("meia-noite do dia 11 em Manaus").isNull();
    }

    @Test
    void anuncioSegueODiaLocal() {
        now(NIGHT_UTC);
        long lastDay = ad(storeId, null, LOCAL_DAY);
        long tomorrow = ad(storeId, NEXT_DAY, null);
        long platformLastDay = ad(null, null, LOCAL_DAY);
        long platformTomorrow = ad(null, NEXT_DAY, null);
        long undated = ad(storeId, null, null);
        assertThat(publicAds()).contains(lastDay, platformLastDay, undated).doesNotContain(tomorrow, platformTomorrow);
    }

    @Test
    void anuncioDaLojaUsaOFusoDelaEODaPlataformaUsaBrasilia() {
        jdbc.update("UPDATE restaurants SET timezone = 'America/Manaus' WHERE id = ?", storeId);
        now("2031-03-11 03:30:00");
        long store = ad(storeId, null, LOCAL_DAY);
        long platform = ad(null, null, LOCAL_DAY);
        assertThat(publicAds()).contains(store).doesNotContain(platform);
    }

    @Test
    void pausaDoDiaPulaORecorrenteDaNoite() {
        assertThat(recurringRun("2025-03-10")).isEqualTo("skipped");
    }

    @Test
    void pausaDoDiaSeguinteNaoPulaORecorrenteDaNoite() {
        assertThat(recurringRun("2025-03-11")).isEqualTo("created");
    }

    @Test
    void faturaImprimeAHoraDaLoja() throws Exception {
        assertThat(invoice()).contains("10/03/2031 21:30");
        jdbc.update("UPDATE restaurants SET timezone = 'America/Manaus' WHERE id = ?", storeId);
        assertThat(invoice()).contains("10/03/2031 20:30");
    }

    @Test
    void cupomValeAteOFimDoUltimoDia() {
        String code = coupon(LOCAL_DAY);
        now(NIGHT_UTC);
        assertThat(expired(code)).as("21h30 do último dia").isFalse();
        now("2031-03-11 03:00:00");
        assertThat(expired(code)).as("meia-noite do dia seguinte").isTrue();
    }

    @Test
    void cupomSemDataNaoVenceEDataInexistenteERecusada() {
        String code = coupon(null);
        assertThat(jdbc.queryForObject("SELECT expires_at IS NULL FROM coupons WHERE code = ?", Boolean.class, code)).isTrue();
        assertThatThrownBy(() -> coupon("2031-02-30")).isInstanceOf(ApiException.class).hasFieldOrPropertyWithValue("status", 400);
    }

    /** Fixa NOW(), CURRENT_DATE() e UTC_TIMESTAMP() desta sessão do banco. */
    private void now(String utc) {
        jdbc.execute("SET timestamp = " + LocalDateTime.parse(utc.replace(' ', 'T')).toEpochSecond(ZoneOffset.UTC));
    }

    private void campaign(String startsAt, String endsAt) {
        insert("INSERT INTO campaigns (restaurant_id, name, type, percent, starts_at, ends_at) VALUES (?, 'Promo', 'basic', 10, ?, ?)", storeId, startsAt, endsAt);
    }

    private CampaignService.Applied discount() {
        return new CampaignService(jdbc).best(storeId, List.of(new CampaignService.Line(1, 5000)));
    }

    private long ad(Long restaurantId, String startsAt, String endsAt) {
        return insert("INSERT INTO advertisements (restaurant_id, title, media_url, starts_at, ends_at, priority, status) VALUES (?, 'Anúncio', '/a.png', ?, ?, 1000, 'approved')",
            restaurantId, startsAt, endsAt);
    }

    private List<Long> publicAds() {
        var controller = new AdvertisementController(mock(AuthService.class), mock(AdminPermissionService.class), mock(AdminAuditService.class), jdbc);
        return controller.publicList().stream().map(ad -> ((Number) ad.get("id")).longValue()).toList();
    }

    /** Recorrência das 21h30 de 10/03/2025 (já vencida) com pausa só no dia informado; devolve o status do ciclo. */
    @SuppressWarnings("unchecked")
    private String recurringRun(String pausedDay) {
        long customerId = customer();
        long subscriptionId = insert("INSERT INTO subscriptions (customer_id, restaurant_id, address_id, next_run_at) VALUES (?, ?, 1, '2025-03-11 00:30:00')", customerId, storeId);
        insert("INSERT INTO subscription_items (subscription_id, product_id) VALUES (?, 1)", subscriptionId);
        insert("INSERT INTO subscription_pauses (subscription_id, starts_at, ends_at) VALUES (?, ?, ?)", subscriptionId, pausedDay, pausedDay);
        OrderService orders = mock(OrderService.class);
        when(orders.create(any(), any())).thenReturn(Map.of("id", order(customerId)));
        ObjectProvider<PlatformTransactionManager> managers = mock(ObjectProvider.class);
        when(managers.getObject()).thenReturn(transactions);
        new RecurringOrderRunner(jdbc, orders, mock(NotificationService.class), managers).runDue();
        return jdbc.queryForObject("SELECT status FROM subscription_order_runs WHERE subscription_id = ?", String.class, subscriptionId);
    }

    private String invoice() throws Exception {
        long orderId = order(customer());
        OrderService orders = mock(OrderService.class);
        when(orders.detail(any(), anyLong())).thenReturn(jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", orderId));
        AuthService auth = mock(AuthService.class);
        when(auth.requireUser(anyString())).thenReturn(new User(1, "Cliente", "cliente@demo.local", "customer", null));
        var controller = new OrderExtrasController(auth, mock(AdminPermissionService.class), mock(AdminAuditService.class), jdbc, orders, null, null, null, null);
        try (PdfReader reader = new PdfReader(controller.invoice("s", orderId).getBody())) {
            return new PdfTextExtractor(reader).getTextFromPage(1);
        }
    }

    private String coupon(String expiresAt) {
        AuthService auth = mock(AuthService.class);
        when(auth.requireUser(any(), any(String[].class))).thenReturn(new User(1, "Dono", "dono@demo.local", "restaurant", storeId));
        String code = "D" + UUID.randomUUID().toString().replace("-", "").toUpperCase(java.util.Locale.ROOT);
        new RestaurantMarketingController(auth, mock(PermissionService.class), mock(ModuleAccessService.class), jdbc, mock(ReferralService.class))
            .createCoupon("s", new RestaurantMarketingController.CouponRequest(code, "percent", 10, null, null, expiresAt, null));
        return code;
    }

    private boolean expired(String code) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT expires_at < NOW() FROM coupons WHERE code = ?", Boolean.class, code));
    }

    private long customer() {
        return insert("INSERT INTO users (name, email, password_hash, role) VALUES ('Cliente da noite', ?, 'hash', 'customer')", UUID.randomUUID() + "@demo.local");
    }

    private long order(long customerId) {
        return insert("INSERT INTO orders (customer_id, restaurant_id, status, total_cents, delivery_address_text, created_at) VALUES (?, ?, 'delivered', 3000, 'Rua A, 1', ?)",
            customerId, storeId, NIGHT_UTC);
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
