package com.foodie.api.restaurant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodie.api.ApiException;
import com.foodie.api.admin.AdminAuditService;
import com.foodie.api.admin.AdminPermissionService;
import com.foodie.api.auth.AuthRepository;
import com.foodie.api.auth.AuthService;
import com.foodie.api.auth.EmailVerificationGuard;
import com.foodie.api.auth.User;
import com.foodie.api.catalog.AddonService;
import com.foodie.api.catalog.CatalogRepository;
import com.foodie.api.catalog.PostalCoverageService;
import com.foodie.api.finance.LedgerService;
import com.foodie.api.hours.RestaurantHoursService;
import com.foodie.api.notifications.NotificationService;
import com.foodie.api.orders.CampaignService;
import com.foodie.api.orders.CartService;
import com.foodie.api.orders.CouponService;
import com.foodie.api.orders.OrderService;
import com.foodie.api.orders.PaymentService;
import com.foodie.api.permissions.PermissionService;
import com.foodie.api.rewards.RewardsService;
import com.foodie.api.routing.DeliveryService;
import com.foodie.api.settings.SettingsService;
import com.foodie.api.subscriptions.SubscriptionBillingAccount;
import com.foodie.api.subscriptions.SubscriptionBillingService;
import com.foodie.api.subscriptions.SubscriptionChargeRepository;
import com.foodie.api.subscriptions.SubscriptionController;
import com.foodie.api.support.SupportActionService;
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
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/**
 * Checklist A6 (09/12/2026): no staging, as lojas com assinatura vencida continuaram abertas e vendendo.
 * A loja some para o cliente quando a assinatura MAIS RECENTE dela está `expired` ou, desde 24/12/2026,
 * `cancelled`; em atraso (`suspended`), ainda vende. A loja com cadastro pendente ou recusado também não vende.
 */
@EnabledIfEnvironmentVariable(named = "FOODIE_INTEGRATION_DB", matches = "1")
class RestaurantVisibilityIntegrationTest {
    private JdbcTemplate jdbc;
    private long packageId;
    private final List<Long> restaurants = new ArrayList<>();
    private User customer;
    private long zoneId;
    private long addressId;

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
        if (customer != null) {
            jdbc.update("DELETE FROM subscriptions WHERE customer_id = ?", customer.id());
            jdbc.update("DELETE FROM cart_items WHERE user_id = ?", customer.id());
            jdbc.update("DELETE FROM restaurant_zones WHERE zone_id = ?", zoneId);
            jdbc.update("DELETE FROM addresses WHERE user_id = ?", customer.id());
            jdbc.update("DELETE FROM users WHERE id = ?", customer.id());
            jdbc.update("DELETE FROM zones WHERE id = ?", zoneId);
        }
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
    void lojaComAssinaturaCanceladaSomeParaOCliente() {
        long cancelled = store("cancelled");
        assertEquals(List.of(), selling(cancelled));
    }

    /** Trocar de plano cancela a assinatura antiga e cria outra: a loja não pode sair do ar por isso. */
    @Test
    void trocarDePlanoNaoBloqueiaALoja() {
        long changedPlan = store("cancelled", "trial");
        long left = store("active", "cancelled");
        assertEquals(List.of(changedPlan), selling(changedPlan, left));
    }

    @Test
    void aLojaCanceladaSeVeNoPainelEOClienteNao() {
        long own = store("cancelled");
        User owner = new User(1, "Dona", "dona@loja.test", "restaurant", own);
        User admin = new User(1, "Admin", "admin@loja.test", "admin", null);
        assertEquals(Map.of(own, false), panel(owner, own));
        assertEquals(Map.of(own, false), panel(admin, own));
        assertEquals(Map.of(), panel(null, own));
    }

    /** A assinatura nova não entra (a auditoria falha depois dela): a antiga continua valendo e a loja, vendendo. */
    @Test
    void falhaAoTrocarDePlanoNaoTiraALojaDoAr() {
        long store = store("active");
        AuthService auth = mock(AuthService.class);
        AdminAuditService audit = mock(AdminAuditService.class);
        doThrow(new IllegalStateException("falha simulada")).when(audit).record(any(), any(), any(), any(), any());
        var target = new SubscriptionController(auth, mock(EmailVerificationGuard.class), mock(AdminPermissionService.class),
            audit, jdbc, mock(SubscriptionChargeRepository.class), mock(PermissionService.class),
            mock(SubscriptionBillingService.class), mock(SubscriptionBillingAccount.class), 15);
        var controller = transactional(target);

        assertThrows(IllegalStateException.class,
            () -> controller.assign("t", new SubscriptionController.AssignRequest(store, packageId, 15)));

        assertEquals(List.of("active"), jdbc.queryForList("SELECT status FROM restaurant_subscriptions WHERE restaurant_id = ?", String.class, store));
        assertEquals(List.of(store), selling(store));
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
    void soALojaAprovadaVende() {
        long approved = store("active");
        long pending = notApproved("pending");
        long denied = notApproved("denied");
        assertEquals(List.of(approved), selling(approved, pending, denied));
    }

    @Test
    void aLojaNaoAprovadaSeVeNoPainelComOMotivoEOClienteNao() {
        long own = notApproved("pending");
        long product = product(own);
        User owner = new User(1, "Dona", "dona@loja.test", "restaurant", own);
        User admin = new User(1, "Admin", "admin@loja.test", "admin", null);
        var catalog = new CatalogRepository(jdbc, new RestaurantHoursService(jdbc));
        assertEquals(Map.of(own, false), panel(owner, own));
        assertEquals(Map.of(own, false), panel(admin, own));
        assertEquals(Map.of(), panel(null, own));
        assertEquals("pending", catalog.restaurants(owner).stream()
            .filter(row -> ((Number) row.get("id")).longValue() == own).findFirst().orElseThrow().get("approval"));
        assertEquals(List.of(product), idsOf(catalog.products(owner), own));
        assertEquals(List.of(), idsOf(catalog.products(null), own));
    }

    @Test
    void aLojaNaoAprovadaNaoRecebePedidoNemRecorrencia() {
        for (String approval : List.of("pending", "denied")) {
            long store = store("active");
            customerNear(store);
            CartService cart = closedStoreCart();
            cart.change(customer, product(store), 0, null, null, 1);
            jdbc.update("UPDATE restaurants SET approval = ? WHERE id = ?", approval, store);

            assertEquals("400 Restaurante indisponível", checkoutError(cart, "take_away"));
            assertEquals("400 Restaurante não atende este endereço ou está fechado", checkoutError(cart, "delivery"));
            ApiException refused = assertThrows(ApiException.class, () -> subscribe(store));
            assertEquals("400 Restaurante indisponível", refused.status() + " " + refused.getMessage());
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE restaurant_id = ?", Integer.class, store));
        }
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
        long product = product(own);
        long category = jdbc.queryForObject("SELECT category_id FROM products WHERE id = ?", Long.class, product);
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

    @Test
    void aRecorrenciaSoECadastradaEmLojaVendendo() {
        long expired = store("expired");
        long cancelled = store("cancelled");
        long active = store("active");
        customerNear(expired, cancelled, active);

        for (long blocked : List.of(expired, cancelled)) {
            ApiException refused = assertThrows(ApiException.class, () -> subscribe(blocked));
            assertEquals("400 Restaurante indisponível", refused.status() + " " + refused.getMessage());
            assertEquals(List.of(), jdbc.queryForList("SELECT id FROM subscriptions WHERE restaurant_id = ?", Long.class, blocked));
        }

        assertEquals(201, subscribe(active));
    }

    /** A recorrência foi criada com a loja vendendo e pausou; a loja foi bloqueada antes de o cliente retomar. */
    @Test
    void aRecorrenciaPausadaSoERetomadaEmLojaVendendo() {
        List<String> blocks = List.of("expired", "cancelled", "pending", "denied");
        long selling = store("active");
        long[] stores = blocks.stream().mapToLong(block -> store("active")).toArray();
        customerNear(selling, stores[0], stores[1], stores[2], stores[3]);
        for (int i = 0; i < stores.length; i++) {
            String block = blocks.get(i);
            long recurring = pausedRecurring(stores[i]);
            block(stores[i], block);

            ApiException refused = assertThrows(ApiException.class, () -> changeRecurring(recurring, "active"), block);
            assertEquals("400 Restaurante indisponível", refused.status() + " " + refused.getMessage(), block);
            assertEquals(Map.of("status", "paused", "last_error", "Falhou antes"), recurring(recurring), block);
        }

        long recurring = pausedRecurring(selling);
        changeRecurring(recurring, "active");
        assertEquals("active", recurring(recurring).get("status"));
    }

    @Test
    void comALojaBloqueadaOClienteAindaPausaECancelaARecorrencia() {
        long store = store("active");
        customerNear(store);
        long recurring = pausedRecurring(store);
        changeRecurring(recurring, "active");
        block(store, "pending");

        changeRecurring(recurring, "paused");
        assertEquals("paused", recurring(recurring).get("status"));
        changeRecurring(recurring, "cancelled");
        assertEquals("cancelled", recurring(recurring).get("status"));

        ApiException refused = assertThrows(ApiException.class, () -> changeRecurring(recurring, "active"));
        assertEquals("409 Recorrência cancelada não pode ser retomada", refused.status() + " " + refused.getMessage());
        ApiException missing = assertThrows(ApiException.class, () -> changeRecurring(Long.MAX_VALUE, "active"));
        assertEquals("404 Assinatura não encontrada", missing.status() + " " + missing.getMessage());
    }

    /** O prato entrou no carrinho com a loja vendendo; a assinatura venceu ou foi cancelada antes de o cliente finalizar. */
    @Test
    void oCarrinhoMontadoAntesDeVencerNaoViraPedido() {
        for (String blocked : List.of("expired", "cancelled")) for (String orderType : List.of("take_away", "delivery")) {
            long store = store("active");
            customerNear(store);
            long product = product(store);
            CartService cart = closedStoreCart();
            cart.change(customer, product, 0, null, null, 1);
            // Vendendo, o pedido passa pela regra da loja e só para no horário (o teste deixa a loja fechada).
            assertEquals("409 Restaurante está fora do horário de funcionamento", checkoutError(cart, orderType));

            jdbc.update("UPDATE restaurant_subscriptions SET status = ? WHERE restaurant_id = ?", blocked, store);

            assertEquals("delivery".equals(orderType) ? "400 Restaurante não atende este endereço ou está fechado" : "400 Restaurante indisponível",
                checkoutError(cart, orderType));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE restaurant_id = ?", Integer.class, store));
        }
    }

    /** O controller com o {@code @Transactional} valendo, como no Spring. */
    private SubscriptionController transactional(SubscriptionController target) {
        var transactions = new TransactionInterceptor();
        transactions.setTransactionManager(new DataSourceTransactionManager(Objects.requireNonNull(jdbc.getDataSource())));
        transactions.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(transactions);
        return (SubscriptionController) factory.getProxy();
    }

    private int subscribe(long restaurantId) {
        return recurringController().createSubscription("t", new SubscriptionController.SubscriptionRequest(restaurantId, addressId, 7, null,
            List.of(new SubscriptionController.Item(product(restaurantId), null, 1)), "cash", null)).getStatusCode().value();
    }

    /** Recorrência que pausou depois de uma falha, como o RecurringOrderRunner deixa. */
    private long pausedRecurring(long restaurantId) {
        subscribe(restaurantId);
        jdbc.update("UPDATE subscriptions SET status = 'paused', last_error = 'Falhou antes' WHERE restaurant_id = ?", restaurantId);
        return Objects.requireNonNull(jdbc.queryForObject("SELECT id FROM subscriptions WHERE restaurant_id = ?", Long.class, restaurantId));
    }

    private void changeRecurring(long id, String status) {
        recurringController().setStatus("t", id, new SubscriptionController.StatusRequest(status));
    }

    private Map<String, Object> recurring(long id) {
        return jdbc.queryForMap("SELECT status, last_error FROM subscriptions WHERE id = ?", id);
    }

    private void block(long restaurantId, String reason) {
        boolean byApproval = List.of("pending", "denied").contains(reason);
        jdbc.update(byApproval ? "UPDATE restaurants SET approval = ? WHERE id = ?"
            : "UPDATE restaurant_subscriptions SET status = ? WHERE restaurant_id = ?", reason, restaurantId);
    }

    private SubscriptionController recurringController() {
        AuthService auth = mock(AuthService.class);
        when(auth.requireUser("t", "customer")).thenReturn(customer);
        return new SubscriptionController(auth, mock(EmailVerificationGuard.class), mock(AdminPermissionService.class),
            mock(AdminAuditService.class), jdbc, mock(SubscriptionChargeRepository.class), mock(PermissionService.class),
            mock(SubscriptionBillingService.class), mock(SubscriptionBillingAccount.class), 15);
    }

    private String checkoutError(CartService cart, String orderType) {
        ApiException error = assertThrows(ApiException.class, () -> cart.checkout(customer, "delivery".equals(orderType) ? addressId : null, 1000, null, null,
            "cash", null, null, null, null, orderType, null, null, null, "85999990000", null));
        return error.status() + " " + error.getMessage();
    }

    /** Carrinho e pedido de verdade no banco; o horário é falso e deixa toda loja fechada. */
    @SuppressWarnings("unchecked")
    private CartService closedStoreCart() {
        RestaurantHoursService closed = mock(RestaurantHoursService.class);
        AddonService addons = new AddonService(jdbc);
        SettingsService settings = mock(SettingsService.class);
        when(settings.bool(any())).thenReturn(true);
        OrderService orders = new OrderService(jdbc, new NamedParameterJdbcTemplate(jdbc), mock(PostalCoverageService.class), closed,
            mock(PaymentService.class), mock(DeliveryService.class), mock(NotificationService.class), addons, mock(CouponService.class),
            mock(CampaignService.class), mock(LedgerService.class), mock(RewardsService.class), mock(SupportActionService.class),
            mock(ObjectProvider.class));
        return new CartService(jdbc, orders, addons, new ObjectMapper(), settings, mock(CampaignService.class), new RestaurantHoursService(jdbc));
    }

    /** Cliente novo com endereço num bairro que as lojas atendem. */
    private void customerNear(long... stores) {
        String suffix = UUID.randomUUID().toString();
        if (customer == null) {
            zoneId = insert("INSERT INTO zones (name, neighborhood_key, slug, city, city_key, state) VALUES ('A6', ?, ?, 'Fortaleza', 'fortaleza', 'CE')",
                "a6 " + suffix, "a6-" + suffix);
            customer = new AuthRepository(jdbc).createCustomer("Cliente A6", "a6-" + suffix + "@demo.local", "hash");
            addressId = insert("INSERT INTO addresses (user_id, zone_id, label, street, number, neighborhood, postal_code) "
                + "VALUES (?, ?, 'Casa', 'Rua A', '1', 'A6', '60000001')", customer.id(), zoneId);
        }
        jdbc.update("DELETE FROM cart_items WHERE user_id = ?", customer.id());
        for (long store : stores) {
            jdbc.update("INSERT INTO restaurant_zones (restaurant_id, zone_id, fee_cents, minimum_order_cents, delivery_minutes) VALUES (?, ?, 0, 0, 20)", store, zoneId);
        }
    }

    private long product(long restaurantId) {
        long category = insert("INSERT INTO categories (restaurant_id, name) VALUES (?, 'Pratos')", restaurantId);
        return insert("INSERT INTO products (restaurant_id, category_id, name, description, price_cents) VALUES (?, ?, 'Prato A6', '', 1000)", restaurantId, category);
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

    /** Loja com a assinatura em dia e o cadastro ainda não aprovado. */
    private long notApproved(String approval) {
        long id = store("active");
        jdbc.update("UPDATE restaurants SET approval = ? WHERE id = ?", approval, id);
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
