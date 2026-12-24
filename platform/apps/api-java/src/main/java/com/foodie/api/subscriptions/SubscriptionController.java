package com.foodie.api.subscriptions;

import com.foodie.api.hours.RestaurantHoursService;
import com.foodie.api.ApiException;
import com.foodie.api.admin.AdminAuditService;
import com.foodie.api.admin.AdminPermissionService;
import com.foodie.api.admin.AdminPermissions;
import com.foodie.api.auth.AuthService;
import com.foodie.api.auth.EmailVerificationGuard;
import com.foodie.api.auth.User;
import com.foodie.api.permissions.PermissionService;
import com.foodie.api.permissions.Permissions;
import com.foodie.api.restaurant.RestaurantVisibility;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Assinatura SaaS da loja (E20) e recorrência de pedido do cliente (E21). */
@RestController
public class SubscriptionController {
    private final AuthService auth;
    private final EmailVerificationGuard verification;
    private final AdminPermissionService permissions;
    private final AdminAuditService audit;
    private final JdbcTemplate jdbc;
    private final SubscriptionChargeRepository charges;
    private final PermissionService restaurantPermissions;
    private final SubscriptionBillingService billing;
    private final SubscriptionBillingAccount account;
    private final int trialDaysDefault;

    public SubscriptionController(AuthService auth, EmailVerificationGuard verification, AdminPermissionService permissions, AdminAuditService audit,
                                  JdbcTemplate jdbc, SubscriptionChargeRepository charges, PermissionService restaurantPermissions,
                                  SubscriptionBillingService billing, SubscriptionBillingAccount account,
                                  @Value("${app.subscriptions.trial-days:15}") int trialDaysDefault) {
        this.auth = auth;
        this.verification = verification;
        this.permissions = permissions;
        this.audit = audit;
        this.jdbc = jdbc;
        this.charges = charges;
        this.restaurantPermissions = restaurantPermissions;
        this.billing = billing;
        this.account = account;
        this.trialDaysDefault = trialDaysDefault;
    }

    // ----- E20: pacotes e assinatura da loja -----

    /**
     * Planos da página pública "Para restaurantes" (S01), sem login. Só os ativos, e só nome, preço e
     * período: nada de id, comissão ou assinaturas. O teste grátis é da instalação, não do plano.
     */
    @GetMapping("/public/subscription-packages")
    public Map<String, Object> publicPackages() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("trial_days", trialDaysDefault);
        result.put("packages", jdbc.queryForList(
            "SELECT name, price_cents, period_days FROM subscription_packages WHERE active = TRUE ORDER BY price_cents, name"));
        return result;
    }

    @GetMapping("/admin/subscription-packages")
    public List<Map<String, Object>> packages(@CookieValue(value = "foodie_session", required = false) String token) {
        admin(token);
        return jdbc.queryForList("SELECT id, name, price_cents, period_days, commission_percent, active FROM subscription_packages ORDER BY price_cents");
    }

    @PostMapping("/admin/subscription-packages")
    public ResponseEntity<Map<String, Object>> createPackage(@CookieValue(value = "foodie_session", required = false) String token,
                                                             @Valid @RequestBody PackageRequest body) {
        User actor = admin(token);
        Integer exists = jdbc.query("SELECT 1 FROM subscription_packages WHERE name = ?", rs -> rs.next() ? 1 : null, body.name().strip());
        if (exists != null) throw new ApiException(409, "Já existe um pacote com este nome");
        var key = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(
                "INSERT INTO subscription_packages (name, price_cents, period_days, commission_percent) VALUES (?, ?, ?, ?)",
                java.sql.Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, body.name().strip());
            statement.setInt(2, body.priceCents());
            statement.setInt(3, body.periodDays());
            statement.setBigDecimal(4, java.math.BigDecimal.ZERO);
            return statement;
        }, key);
        long id = key.getKey().longValue();
        audit.record(actor, "create", "subscription_package", id, body.name().strip());
        return ResponseEntity.status(201).body(Map.of("id", id));
    }

    @DeleteMapping("/admin/subscription-packages/{id}")
    public Map<String, Boolean> deletePackage(@CookieValue(value = "foodie_session", required = false) String token, @PathVariable @Positive long id) {
        admin(token);
        jdbc.update("DELETE FROM subscription_packages WHERE id = ?", id);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/restaurant-subscriptions")
    public List<Map<String, Object>> restaurantSubscriptions(@CookieValue(value = "foodie_session", required = false) String token) {
        admin(token);
        return jdbc.queryForList(
            "SELECT rs.id, rs.restaurant_id, r.name AS restaurant_name, rs.package_id, p.name AS package_name, rs.status, rs.starts_at, rs.ends_at, rs.trial_ends_at "
                + "FROM restaurant_subscriptions rs JOIN restaurants r ON r.id = rs.restaurant_id JOIN subscription_packages p ON p.id = rs.package_id "
                + "ORDER BY rs.id DESC LIMIT 200");
    }

    /** Troca o plano: cancela a assinatura atual e cria a nova juntas, porque a cancelada sozinha bloqueia a loja. */
    @PostMapping("/admin/restaurant-subscriptions")
    @Transactional
    public ResponseEntity<Map<String, Object>> assign(@CookieValue(value = "foodie_session", required = false) String token,
                                                      @Valid @RequestBody AssignRequest body) {
        User actor = admin(token);
        Map<String, Object> pkg = jdbc.queryForList("SELECT id, price_cents, period_days FROM subscription_packages WHERE id = ?", body.packageId())
            .stream().findFirst().orElseThrow(() -> new ApiException(400, "Pacote não encontrado"));
        Integer restaurant = jdbc.query("SELECT 1 FROM restaurants WHERE id = ?", rs -> rs.next() ? 1 : null, body.restaurantId());
        if (restaurant == null) throw new ApiException(400, "Restaurante não encontrado");
        jdbc.update("UPDATE restaurant_subscriptions SET status = 'cancelled' WHERE restaurant_id = ? AND status IN ('trial','active','suspended')", body.restaurantId());
        // Sem trialDays informado, vale o padrão da instalação (15 dias); 0 significa sem trial.
        int trialDays = body.trialDays() == null ? trialDaysDefault : body.trialDays();
        String status = trialDays > 0 ? "trial" : "active";
        boolean trial = "trial".equals(status);
        var key = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(
                "INSERT INTO restaurant_subscriptions (restaurant_id, package_id, status, ends_at, trial_ends_at, next_charge_at) VALUES (?, ?, ?, "
                    + "DATE_ADD(NOW(), INTERVAL ? DAY), " + (trial ? "DATE_ADD(NOW(), INTERVAL ? DAY)" : "NULL") + ", "
                    + (trial ? "DATE_ADD(NOW(), INTERVAL ? DAY)" : "NOW()") + ")",
                java.sql.Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, body.restaurantId());
            statement.setLong(2, body.packageId());
            statement.setString(3, status);
            // No trial, o período termina no fim do trial: a 1ª cobrança sai ali (ends_at == next_charge_at).
            statement.setInt(4, trial ? trialDays : ((Number) pkg.get("period_days")).intValue());
            if (trial) {
                statement.setInt(5, trialDays);
                statement.setInt(6, trialDays);
            }
            return statement;
        }, key);
        long id = key.getKey().longValue();
        jdbc.update("INSERT INTO subscription_transactions (restaurant_id, subscription_id, package_id, amount_cents) VALUES (?, ?, ?, ?)",
            body.restaurantId(), id, body.packageId(), ((Number) pkg.get("price_cents")).intValue());
        audit.record(actor, "create", "restaurant_subscription", id, "Assinatura do restaurante " + body.restaurantId());
        return ResponseEntity.status(201).body(Map.of("id", id, "status", status));
    }

    @PatchMapping("/admin/restaurant-subscriptions/{id}")
    public Map<String, Boolean> changeStatus(@CookieValue(value = "foodie_session", required = false) String token,
                                             @PathVariable @Positive long id, @Valid @RequestBody RestaurantStatusRequest body) {
        User actor = admin(token);
        List<String> current = jdbc.queryForList("SELECT status FROM restaurant_subscriptions WHERE id = ?", String.class, id);
        if (current.isEmpty()) throw new ApiException(404, "Assinatura não encontrada");
        String previous = current.getFirst();
        // Reativar uma assinatura vencida/em atraso/cancelada: a dívida antiga deixa de valer e a
        // próxima verificação gera a cobrança do ciclo. Sem limpar `delinquent_since`, o job a
        // expiraria de novo na rodada seguinte (a carência já tinha vencido).
        boolean reactivating = ("active".equals(body.status()) && !"active".equals(previous) && !"trial".equals(previous))
            || ("suspended".equals(body.status()) && ("expired".equals(previous) || "cancelled".equals(previous)));
        int changed = reactivating
            ? jdbc.update("UPDATE restaurant_subscriptions SET status = CASE WHEN ends_at IS NOT NULL AND ends_at < NOW() THEN 'suspended' ELSE ? END, "
                + "delinquent_since = NULL, next_charge_at = NOW() WHERE id = ?", body.status(), id)
            : jdbc.update("UPDATE restaurant_subscriptions SET status = ? WHERE id = ?", body.status(), id);
        if (changed == 0) throw new ApiException(404, "Assinatura não encontrada");
        audit.record(actor, "update", "restaurant_subscription", id, "Situação pedida: " + body.status() + " (antes: " + previous + ")");
        return Map.of("ok", true);
    }

    /** As cobranças da assinatura de uma loja, para o admin observar (o recibo da loja vem no PR 2). */
    @GetMapping("/admin/subscription-charges")
    public List<Map<String, Object>> adminCharges(@CookieValue(value = "foodie_session", required = false) String token,
                                                  @RequestParam @Positive long restaurantId) {
        admin(token);
        return charges.listByRestaurant(restaurantId, 100);
    }

    /** As cobranças da própria loja. */
    @GetMapping("/restaurant/subscription/charges")
    public List<Map<String, Object>> myCharges(@CookieValue(value = "foodie_session", required = false) String token) {
        User owner = auth.requireUser(token, "restaurant");
        if (owner.restaurantId() == null) throw new ApiException(403, "Acesso não autorizado");
        restaurantPermissions.require(owner, Permissions.PAYMENTS_MANAGE);
        return charges.listByRestaurant(owner.restaurantId(), 100);
    }

    /** Plano atual da loja, a cobrança viva e a public key do cartão (a tela de assinatura, spec §9). */
    @GetMapping("/restaurant/subscription")
    public Map<String, Object> mySubscription(@CookieValue(value = "foodie_session", required = false) String token) {
        User owner = auth.requireUser(token, "restaurant");
        if (owner.restaurantId() == null) throw new ApiException(403, "Acesso não autorizado");
        restaurantPermissions.require(owner, Permissions.PAYMENTS_MANAGE);
        return subscriptionSnapshot(owner.restaurantId());
    }

    /** Cobra o ciclo no cartão, com o token gerado pelo Brick no navegador. */
    @PostMapping("/restaurant/subscription/charges")
    public Map<String, Object> chargeCard(@CookieValue(value = "foodie_session", required = false) String token,
                                          @Valid @RequestBody CardChargeRequest body) {
        User owner = auth.requireUser(token, "restaurant");
        if (owner.restaurantId() == null) throw new ApiException(403, "Acesso não autorizado");
        restaurantPermissions.require(owner, Permissions.PAYMENTS_MANAGE);
        billing.chargeCard(currentSubscriptionId(owner.restaurantId()),
            new SubscriptionBillingService.CardIntent(body.cardToken(), body.installments(), body.docType(), body.docNumber(),
                body.paymentMethodId(), body.payerEmail()));
        return subscriptionSnapshot(owner.restaurantId());
    }

    /** Confere no provedor o resultado do cartão (3DS/análise) sem depender do webhook. */
    @PostMapping("/restaurant/subscription/charges/{id}/refresh")
    public Map<String, Object> refreshCard(@CookieValue(value = "foodie_session", required = false) String token,
                                           @PathVariable @Positive long id) {
        User owner = auth.requireUser(token, "restaurant");
        if (owner.restaurantId() == null) throw new ApiException(403, "Acesso não autorizado");
        restaurantPermissions.require(owner, Permissions.PAYMENTS_MANAGE);
        billing.refreshCard(owner.restaurantId(), id);
        return subscriptionSnapshot(owner.restaurantId());
    }

    /** Desiste do desafio 3DS e libera outro cartão ou Pix. */
    @PostMapping("/restaurant/subscription/charges/{id}/abandon")
    public Map<String, Object> abandonCard(@CookieValue(value = "foodie_session", required = false) String token,
                                           @PathVariable @Positive long id) {
        User owner = auth.requireUser(token, "restaurant");
        if (owner.restaurantId() == null) throw new ApiException(403, "Acesso não autorizado");
        restaurantPermissions.require(owner, Permissions.PAYMENTS_MANAGE);
        billing.abandonCard(owner.restaurantId(), id);
        return subscriptionSnapshot(owner.restaurantId());
    }

    private Map<String, Object> subscriptionSnapshot(long restaurantId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT rs.id, p.name AS package_name, p.price_cents, p.period_days, rs.status, rs.starts_at, rs.ends_at, rs.trial_ends_at, rs.next_charge_at, rs.delinquent_since "
                + "FROM restaurant_subscriptions rs JOIN subscription_packages p ON p.id = rs.package_id "
                + "WHERE rs.restaurant_id = ? ORDER BY rs.id DESC LIMIT 1", restaurantId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("subscription", rows.isEmpty() ? null : rows.getFirst());
        result.put("charge", charges.findLiveByRestaurant(restaurantId).orElse(null));
        result.put("publicKey", account.publicKey());
        result.put("cardEnabled", account.cardEnabled());
        return result;
    }

    private long currentSubscriptionId(long restaurantId) {
        List<Long> ids = jdbc.query("SELECT id FROM restaurant_subscriptions WHERE restaurant_id = ? AND status IN ('trial','active','suspended') ORDER BY id DESC LIMIT 1",
            (rs, row) -> rs.getLong(1), restaurantId);
        if (ids.isEmpty()) throw new ApiException(409, "A loja não tem assinatura em cobrança");
        return ids.getFirst();
    }

    // ----- E21: recorrência do cliente -----

    @GetMapping("/me/subscriptions")
    public List<Map<String, Object>> mySubscriptions(@CookieValue(value = "foodie_session", required = false) String token) {
        User customer = auth.requireUser(token, "customer");
        return jdbc.queryForList(
            "SELECT s.id, s.restaurant_id, r.name AS restaurant_name, s.address_id, s.payment_method, s.frequency_days, s.next_run_at, s.status, s.notes, s.last_error, s.created_at "
                + "FROM subscriptions s JOIN restaurants r ON r.id = s.restaurant_id WHERE s.customer_id = ? ORDER BY s.id DESC", customer.id());
    }

    @GetMapping("/me/subscriptions/{id}/runs")
    public List<Map<String, Object>> runs(@CookieValue(value = "foodie_session", required = false) String token,
                                          @PathVariable @Positive long id) {
        User customer = auth.requireUser(token, "customer");
        Integer own = jdbc.query("SELECT 1 FROM subscriptions WHERE id = ? AND customer_id = ?", rs -> rs.next() ? 1 : null, id, customer.id());
        if (own == null) throw new ApiException(404, "Assinatura não encontrada");
        return jdbc.queryForList("SELECT scheduled_for, order_id, status, reason, created_at FROM subscription_order_runs WHERE subscription_id = ? ORDER BY id DESC LIMIT 30", id);
    }

    @PostMapping("/me/subscriptions")
    @Transactional
    public ResponseEntity<Map<String, Object>> createSubscription(@CookieValue(value = "foodie_session", required = false) String token,
                                                                  @Valid @RequestBody SubscriptionRequest body) {
        User customer = auth.requireUser(token, "customer");
        verification.requireVerified(customer);
        List<String> restaurant = jdbc.query("SELECT r.timezone FROM restaurants r WHERE r.id = ? AND " + RestaurantVisibility.SELLING, (rs, row) -> rs.getString(1), body.restaurantId());
        if (restaurant.isEmpty()) throw new ApiException(400, "Restaurante indisponível");
        Integer address = jdbc.query("SELECT 1 FROM addresses WHERE id = ? AND user_id = ?", rs -> rs.next() ? 1 : null, body.addressId(), customer.id());
        if (address == null) throw new ApiException(400, "Endereço não encontrado");
        Integer coverage = jdbc.query("SELECT 1 FROM addresses a JOIN restaurant_zones rz ON rz.zone_id = a.zone_id AND rz.active = TRUE WHERE a.id = ? AND rz.restaurant_id = ?", rs -> rs.next() ? 1 : null, body.addressId(), body.restaurantId());
        if (coverage == null) throw new ApiException(400, "Restaurante não atende este endereço");
        Set<String> unique = new HashSet<>();
        for (Item item : body.items()) {
            if (!unique.add(item.productId() + ":" + item.variationId())) throw new ApiException(400, "Item repetido na recorrência");
            Integer product = jdbc.query("SELECT 1 FROM products WHERE id = ? AND restaurant_id = ? AND available = TRUE", rs -> rs.next() ? 1 : null, item.productId(), body.restaurantId());
            if (product == null) throw new ApiException(400, "Produto indisponível para este restaurante");
            if (item.variationId() != null) {
                Integer variation = jdbc.query("SELECT 1 FROM product_variations WHERE id = ? AND product_id = ? AND available = TRUE", rs -> rs.next() ? 1 : null, item.variationId(), item.productId());
                if (variation == null) throw new ApiException(400, "Variação indisponível para este produto");
            }
        }
        // `firstRunAt` é a hora LOCAL da loja (datetime-local). Vira um instante no fuso dela e é gravado
        // relativo ao NOW() do banco, o mesmo relógio que o RecurringOrderRunner compara.
        java.time.Instant now = java.time.Instant.now();
        java.time.Instant firstRun;
        try {
            firstRun = body.firstRunAt() == null || body.firstRunAt().isBlank()
                ? now.plus(java.time.Duration.ofDays(body.frequencyDays()))
                : java.time.LocalDateTime.parse(body.firstRunAt()).atZone(RestaurantHoursService.zone(restaurant.getFirst())).toInstant();
        } catch (java.time.format.DateTimeParseException error) {
            throw new ApiException(400, "Data do primeiro ciclo inválida");
        }
        if (firstRun.isBefore(now.plus(java.time.Duration.ofMinutes(15)))
            || firstRun.isAfter(now.plus(java.time.Duration.ofDays(90)))) {
            throw new ApiException(400, "Escolha o primeiro ciclo entre 15 minutos e 90 dias");
        }
        final long nextRunInSeconds = java.time.Duration.between(now, firstRun).getSeconds();
        var key = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(
                "INSERT INTO subscriptions (customer_id, restaurant_id, address_id, frequency_days, next_run_at, notes, payment_method) VALUES (?, ?, ?, ?, DATE_ADD(NOW(), INTERVAL ? SECOND), ?, ?)",
                java.sql.Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, customer.id());
            statement.setLong(2, body.restaurantId());
            if (body.addressId() == null) statement.setNull(3, java.sql.Types.BIGINT); else statement.setLong(3, body.addressId());
            statement.setInt(4, body.frequencyDays());
            statement.setLong(5, nextRunInSeconds);
            statement.setString(6, body.notes() == null ? "" : body.notes().strip());
            statement.setString(7, body.paymentMethod());
            return statement;
        }, key);
        long id = key.getKey().longValue();
        for (Item item : body.items()) {
            jdbc.update("INSERT INTO subscription_items (subscription_id, product_id, variation_id, quantity) VALUES (?, ?, ?, ?)",
                id, item.productId(), item.variationId(), item.quantity());
        }
        return ResponseEntity.status(201).body(Map.of("id", id, "status", "active"));
    }

    @PatchMapping("/me/subscriptions/{id}/status")
    public Map<String, Boolean> setStatus(@CookieValue(value = "foodie_session", required = false) String token,
                                          @PathVariable @Positive long id, @Valid @RequestBody StatusRequest body) {
        User customer = auth.requireUser(token, "customer");
        if (!List.of("active", "paused", "cancelled").contains(body.status())) throw new ApiException(400, "Status inválido");
        Integer cancelled = jdbc.query("SELECT 1 FROM subscriptions WHERE id = ? AND customer_id = ? AND status = 'cancelled'", rs -> rs.next() ? 1 : null, id, customer.id());
        if (cancelled != null && !"cancelled".equals(body.status())) throw new ApiException(409, "Recorrência cancelada não pode ser retomada");
        if ("active".equals(body.status())) {
            // Sem isto a retomada parecia dar certo, e no dia o pedido era recusado e a recorrência pausava de novo.
            Boolean selling = jdbc.query("SELECT " + RestaurantVisibility.SELLING + " FROM subscriptions s JOIN restaurants r ON r.id = s.restaurant_id"
                + " WHERE s.id = ? AND s.customer_id = ?", rs -> rs.next() ? rs.getBoolean(1) : null, id, customer.id());
            if (Boolean.FALSE.equals(selling)) throw new ApiException(400, "Restaurante indisponível");
        }
        if (jdbc.update("UPDATE subscriptions SET status = ?, last_error = IF(? = 'active', NULL, last_error) WHERE id = ? AND customer_id = ?", body.status(), body.status(), id, customer.id()) == 0) {
            throw new ApiException(404, "Assinatura não encontrada");
        }
        return Map.of("ok", true);
    }

    @PostMapping("/me/subscriptions/{id}/pauses")
    public ResponseEntity<Map<String, Object>> pause(@CookieValue(value = "foodie_session", required = false) String token,
                                                     @PathVariable @Positive long id, @Valid @RequestBody PauseRequest body) {
        User customer = auth.requireUser(token, "customer");
        Integer own = jdbc.query("SELECT 1 FROM subscriptions WHERE id = ? AND customer_id = ?", rs -> rs.next() ? 1 : null, id, customer.id());
        if (own == null) throw new ApiException(404, "Assinatura não encontrada");
        jdbc.update("INSERT INTO subscription_pauses (subscription_id, starts_at, ends_at) VALUES (?, ?, ?)", id, body.startsAt(), body.endsAt());
        return ResponseEntity.status(201).body(Map.of("ok", true));
    }

    private User admin(String token) {
        User user = auth.requireUser(token, "admin");
        permissions.require(user, AdminPermissions.SETTINGS_MANAGE);
        return user;
    }

    public record PackageRequest(@NotBlank @Size(min = 2, max = 120) String name,
                                 @Min(0) @Max(100_000_000) int priceCents,
                                 @Min(1) @Max(3650) int periodDays) {}
    public record AssignRequest(@Positive long restaurantId, @Positive long packageId, @Min(0) @Max(365) Integer trialDays) {}
    public record RestaurantStatusRequest(@NotBlank @Pattern(regexp = "trial|active|expired|cancelled|suspended") String status) {}
    public record StatusRequest(@NotBlank @Pattern(regexp = "trial|active|expired|cancelled|paused|suspended") String status) {}
    public record CardChargeRequest(@NotBlank @Size(max = 255) String cardToken,
                                    @Min(1) @Max(24) Integer installments,
                                    @NotBlank @Pattern(regexp = "CPF|CNPJ") String docType,
                                    @NotBlank @Size(max = 30) String docNumber,
                                    @Size(max = 64) String paymentMethodId,
                                    @Email @Size(max = 255) String payerEmail) {}
    public record SubscriptionRequest(@Positive long restaurantId, @Positive Long addressId,
                                      @Min(1) @Max(90) int frequencyDays,
                                      @Size(max = 255) String notes,
                                      @NotEmpty @Size(max = 30) List<@Valid Item> items,
                                      @NotBlank @Pattern(regexp = "cash|card|pix") String paymentMethod,
                                      @Size(max = 30) String firstRunAt) {}
    public record Item(@Positive long productId, @Positive Long variationId, @Min(1) @Max(50) int quantity) {}
    public record PauseRequest(@NotBlank @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String startsAt,
                               @NotBlank @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String endsAt) {}
}
