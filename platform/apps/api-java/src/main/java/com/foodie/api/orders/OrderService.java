package com.foodie.api.orders;

import com.foodie.api.restaurant.RestaurantVisibility;
import com.foodie.api.ApiException;
import com.foodie.api.auth.User;
import com.foodie.api.catalog.AddonService;
import com.foodie.api.catalog.PostalCoverageService;
import com.foodie.api.finance.LedgerService;
import com.foodie.api.hours.RestaurantHoursService;
import com.foodie.api.notifications.NotificationService;
import com.foodie.api.rewards.RewardsService;
import com.foodie.api.routing.DeliveryService;
import com.foodie.api.support.SupportActionService;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    static final String ORDER_INSERT = "INSERT INTO orders (customer_id, restaurant_id, zone_id, address_id, delivery_address_text, subtotal_cents, delivery_fee_cents, discount_cents, coupon_code, total_cents, distance_meters, duration_seconds, scheduled_at, order_type, table_id, party_size, service_fee_cents, table_session_id, tip_cents, contact_phone) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    /** Telefone de contato gravado no pedido: só na entrega, só dígitos (área do entregador, parte A). */
    static String contactPhoneFor(boolean deliveryOrder, String raw) {
        return deliveryOrder ? ContactPhone.normalize(raw) : null;
    }
    /** Pedido de entrega de loja que exige o código ganha um (entregador, parte B). Linha sem a coluna => não. */
    static boolean wantsDeliveryCode(boolean deliveryOrder, Map<String, Object> restaurant) {
        return deliveryOrder && truthy(restaurant.get("require_delivery_code"));
    }

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate namedJdbc;
    private final PostalCoverageService postalCoverage;
    private final RestaurantHoursService hours;
    private final PaymentService payments;
    private final DeliveryService delivery;
    private final NotificationService notifications;
    private final AddonService addonService;
    private final CouponService couponService;
    private final CampaignService campaignService;
    private final LedgerService ledger;
    private final RewardsService rewards;
    private final SupportActionService support;
    private final TransactionOperations expiryTx;

    @Autowired
    public OrderService(JdbcTemplate jdbc, NamedParameterJdbcTemplate namedJdbc, PostalCoverageService postalCoverage, RestaurantHoursService hours, PaymentService payments, DeliveryService delivery, NotificationService notifications, AddonService addonService, CouponService couponService, CampaignService campaignService, LedgerService ledger, RewardsService rewards, SupportActionService support,
                        ObjectProvider<PlatformTransactionManager> transactions) {
        // Gerenciador resolvido só na hora de expirar (como no PaymentAccountService): o contexto sem banco
        // do OpenApiDumpTest não tem gerenciador de transação.
        this(jdbc, namedJdbc, postalCoverage, hours, payments, delivery, notifications, addonService, couponService, campaignService, ledger, rewards, support,
            lazyExpiryTransaction(transactions));
    }

    OrderService(JdbcTemplate jdbc, NamedParameterJdbcTemplate namedJdbc, PostalCoverageService postalCoverage, RestaurantHoursService hours, PaymentService payments, DeliveryService delivery, NotificationService notifications, AddonService addonService, CouponService couponService, CampaignService campaignService, LedgerService ledger, RewardsService rewards, SupportActionService support) {
        this(jdbc, namedJdbc, postalCoverage, hours, payments, delivery, notifications, addonService, couponService, campaignService, ledger, rewards, support,
            TransactionOperations.withoutTransaction());
    }

    OrderService(JdbcTemplate jdbc, NamedParameterJdbcTemplate namedJdbc, PostalCoverageService postalCoverage, RestaurantHoursService hours, PaymentService payments, DeliveryService delivery, NotificationService notifications, AddonService addonService, CouponService couponService, CampaignService campaignService, LedgerService ledger, RewardsService rewards, SupportActionService support,
                 TransactionOperations expiryTx) {
        this.expiryTx = expiryTx;
        this.jdbc = jdbc;
        this.namedJdbc = namedJdbc;
        this.postalCoverage = postalCoverage;
        this.hours = hours;
        this.payments = payments;
        this.delivery = delivery;
        this.notifications = notifications;
        this.addonService = addonService;
        this.couponService = couponService;
        this.campaignService = campaignService;
        this.ledger = ledger;
        this.rewards = rewards;
        this.support = support;
    }

    @Transactional
    public Map<String, Object> create(User customer, OrderController.OrderRequest request) {
        String orderType = request.orderType() == null || request.orderType().isBlank() ? "delivery" : request.orderType();
        if (!Set.of("delivery", "take_away", "dine_in").contains(orderType)) throw new ApiException(400, "Tipo de pedido inválido");
        boolean deliveryOrder = "delivery".equals(orderType);
        Set<Long> distinctIds = new HashSet<>();
        Set<String> distinctLines = new HashSet<>();
        for (var item : request.items()) {
            if (!distinctLines.add(item.lineKey())) throw new ApiException(400, "Item repetido no pedido");
            distinctIds.add(item.productId());
        }
        Map<String, Object> address = null;
        long zoneId;
        List<Map<String, Object>> restaurants;
        if (deliveryOrder) {
            List<Map<String, Object>> addresses = jdbc.queryForList(
                "SELECT a.id, a.zone_id, a.postal_code, a.street, a.number, a.neighborhood, a.complement, a.latitude, a.longitude, z.city, z.state FROM addresses a JOIN zones z ON z.id = a.zone_id AND z.active = TRUE WHERE a.id = ? AND a.user_id = ?",
                request.addressId(), customer.id()
            );
            if (addresses.isEmpty()) throw new ApiException(400, "Endereço não encontrado ou zona indisponível");
            address = addresses.getFirst();
            zoneId = number(address, "zone_id");
            if (address.get("postal_code") == null) throw new ApiException(409, "Recadastre o endereço com CEP antes de pedir");
            postalCoverage.requireAddressZone((String) address.get("postal_code"), zoneId);
            // A taxa, o mínimo e o tempo são da loja naquele bairro (restaurant_zones), não do bairro.
            restaurants = jdbc.queryForList(
                "SELECT r.timezone, r.latitude, r.longitude, r.service_fee_percent, r.require_delivery_code, r.prep_minutes, "
                    + "rz.fee_cents, rz.minimum_order_cents, rz.delivery_minutes FROM restaurants r JOIN restaurant_zones rz ON rz.restaurant_id = r.id "
                    + "WHERE r.id = ? AND " + RestaurantVisibility.SELLING + " AND rz.zone_id = ? AND rz.active = TRUE FOR UPDATE",
                request.restaurantId(), zoneId
            );
            if (restaurants.isEmpty()) throw new ApiException(400, "Restaurante não atende este endereço ou está fechado");
            address = withDeliveryTerms(address, restaurants.getFirst());
        } else {
            zoneId = 0;
            restaurants = jdbc.queryForList(
                "SELECT r.timezone, r.latitude, r.longitude, r.service_fee_percent, r.prep_minutes FROM restaurants r WHERE r.id = ? AND " + RestaurantVisibility.SELLING + " FOR UPDATE",
                request.restaurantId()
            );
            if (restaurants.isEmpty()) throw new ApiException(400, "Restaurante indisponível");
        }
        String timezone = (String) restaurants.getFirst().get("timezone");
        double serviceFeePercent = "dine_in".equals(orderType) ? ((Number) restaurants.getFirst().get("service_fee_percent")).doubleValue() : 0;
        // O horário escolhido no checkout é a hora LOCAL da loja (campo datetime-local). Antes era comparado
        // com o relógio do servidor (UTC) e gravado como se fosse UTC: agendar para as próximas ~3h falhava e
        // o pedido "vencia" 3h antes. Agora vira um instante no fuso da loja e é gravado relativo ao NOW() do
        // banco, o mesmo relógio de created_at e da expiração.
        ZoneId zone = RestaurantHoursService.zone(timezone);
        LocalDateTime scheduledAt = null;
        Long scheduledInSeconds = null;
        if (request.scheduledFor() != null && !request.scheduledFor().isBlank()) {
            try {
                scheduledAt = LocalDateTime.parse(request.scheduledFor().trim());
            } catch (java.time.format.DateTimeParseException error) {
                throw new ApiException(400, "Data de agendamento inválida");
            }
            scheduledInSeconds = scheduleDelaySeconds(scheduledAt, zone, Instant.now());
            hours.requireOpenAt(request.restaurantId(), timezone, scheduledAt);
        } else if (!hours.isOpen(request.restaurantId(), timezone)) {
            throw new ApiException(409, "Restaurante está fora do horário de funcionamento");
        }
        // Janela de disponibilidade do produto na hora local da loja (na hora agendada, se houver).
        LocalTime productTime = scheduledAt != null ? scheduledAt.toLocalTime() : LocalTime.now(zone);
        List<Map<String, Object>> rows = namedJdbc.queryForList(
            "SELECT id, name, price_cents, stock FROM products WHERE restaurant_id = :restaurantId AND available = TRUE AND id IN (:ids) "
                + "AND (available_from IS NULL OR available_until IS NULL OR :localTime BETWEEN available_from AND available_until) FOR UPDATE",
            new MapSqlParameterSource("restaurantId", request.restaurantId()).addValue("ids", distinctIds)
                .addValue("localTime", java.sql.Time.valueOf(productTime.withNano(0)))
        );
        if (rows.size() != distinctIds.size()) throw new ApiException(400, "Há produtos indisponíveis");
        Map<Long, Map<String, Object>> products = new HashMap<>();
        Map<Long, Integer> needed = new HashMap<>();
        for (Map<String, Object> row : rows) products.put(number(row, "id"), row);
        for (var item : request.items()) needed.merge(item.productId(), item.quantity(), Integer::sum);
        for (Map.Entry<Long, Integer> entry : needed.entrySet()) {
            Object stock = products.get(entry.getKey()).get("stock");
            if (stock != null && ((Number) stock).intValue() < entry.getValue()) {
                throw new ApiException(409, "Estoque insuficiente para " + products.get(entry.getKey()).get("name"));
            }
        }
        Set<Long> variationIds = new HashSet<>();
        for (var item : request.items()) if (item.variationId() != null) variationIds.add(item.variationId());
        Map<Long, Map<String, Object>> variations = new HashMap<>();
        if (!variationIds.isEmpty()) {
            List<Map<String, Object>> variationRows = namedJdbc.queryForList(
                "SELECT v.id, v.product_id, v.name, v.price_delta_cents FROM product_variations v WHERE v.available = TRUE AND v.id IN (:ids)",
                new MapSqlParameterSource("ids", variationIds)
            );
            for (Map<String, Object> row : variationRows) variations.put(number(row, "id"), row);
            if (variations.size() != variationIds.size()) throw new ApiException(400, "Há variações indisponíveis");
        }
        Map<String, Long> unitPrices = new HashMap<>();
        Map<String, List<Map<String, Object>>> addonsByLine = new HashMap<>();
        long subtotal = 0;
        try {
            for (var item : request.items()) {
                long variationId = item.variationId() == null ? 0 : item.variationId();
                String lineKey = item.lineKey();
                long unit = number(products.get(item.productId()), "price_cents");
                if (variationId != 0) {
                    Map<String, Object> variation = variations.get(variationId);
                    if (variation == null || number(variation, "product_id") != item.productId()) {
                        throw new ApiException(400, "Variação não pertence ao produto");
                    }
                    unit = Math.addExact(unit, number(variation, "price_delta_cents"));
                }
                List<Map<String, Object>> addons = addonService.validate(item.productId(), variationId, item.addonIds());
                unit = Math.addExact(unit, addonService.priceCents(addons));
                addonsByLine.put(lineKey, addons);
                unitPrices.put(lineKey, unit);
                subtotal = Math.addExact(subtotal, Math.multiplyExact(unit, item.quantity()));
            }
        } catch (ArithmeticException error) {
            throw new ApiException(400, "Valor do pedido inválido");
        }
        DeliveryService.Estimate estimate = deliveryOrder ? delivery.estimate(address, restaurants.getFirst(), address) : null;
        long fee = estimate == null ? 0 : estimate.feeCents();
        CouponService.Applied coupon = null;
        if (request.couponCode() != null && !request.couponCode().isBlank()) {
            coupon = couponService.validate(request.couponCode(), request.restaurantId(), subtotal, customer.id());
        }
        CampaignService.Applied campaign = campaignService.best(request.restaurantId(), request.items().stream()
            .map(item -> new CampaignService.Line(item.productId(),
                unitPrices.get(item.lineKey()) * item.quantity()))
            .toList());
        long campaignDiscount = campaign == null ? 0 : campaign.discountCents();
        long discount = Math.min(subtotal, campaignDiscount + (coupon == null ? 0 : coupon.discountCents()));
        long minimum = deliveryOrder ? number(address, "minimum_order_cents") : 0;
        long total = Math.max(0, OrderWorkflow.total(subtotal, fee, minimum) - discount);
        long serviceFee = serviceFeePercent <= 0 ? 0 : Math.round(total * serviceFeePercent / 100.0);
        long tip = request.tipCents() == null ? 0 : Math.max(0, Math.min(request.tipCents(), 100_000));
        long finalTotal = total + serviceFee;
        long payable = finalTotal + tip;
        long finalSubtotal = subtotal;
        Long distanceMeters = estimate == null ? null : estimate.distanceMeters();
        Long durationSeconds = estimate == null ? null : estimate.durationSeconds();
        String addressText;
        if (deliveryOrder) {
            String complement = (String) address.get("complement");
            addressText = address.get("street") + ", " + address.get("number")
                + (complement == null || complement.isEmpty() ? "" : ", " + complement)
                + " • " + address.get("neighborhood") + " • " + address.get("city") + "/" + address.get("state") + " • CEP " + address.get("postal_code");
        } else {
            addressText = "dine_in".equals(orderType) ? "Consumo no local" : "Retirada no local";
        }

        final Long tableIdForOrder;
        final Integer partySizeForOrder;
        final Long sessionIdForOrder;
        if ("dine_in".equals(orderType)) {
            if (request.tableId() == null) throw new ApiException(400, "Selecione a mesa para consumo no local");
            List<Map<String, Object>> tables = jdbc.queryForList(
                "SELECT id, capacity FROM restaurant_tables WHERE id = ? AND restaurant_id = ? AND active = TRUE",
                request.tableId(), request.restaurantId()
            );
            if (tables.isEmpty()) throw new ApiException(400, "Mesa indisponível");
            int capacity = ((Number) tables.getFirst().get("capacity")).intValue();
            int party = request.partySize() == null ? 1 : request.partySize();
            if (party < 1 || party > capacity) throw new ApiException(400, "Número de pessoas acima da capacidade da mesa");
            tableIdForOrder = request.tableId();
            partySizeForOrder = party;
            List<Long> sessions = jdbc.query(
                "SELECT id FROM table_sessions WHERE table_id = ? AND restaurant_id = ? AND status = 'open' ORDER BY id DESC LIMIT 1 FOR UPDATE",
                (rs, row) -> rs.getLong(1), request.tableId(), request.restaurantId()
            );
            if (sessions.isEmpty()) {
                GeneratedKeyHolder sessionKey = new GeneratedKeyHolder();
                jdbc.update(connection -> {
                    PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO table_sessions (restaurant_id, table_id) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS);
                    statement.setLong(1, request.restaurantId());
                    statement.setLong(2, request.tableId());
                    return statement;
                }, sessionKey);
                sessionIdForOrder = sessionKey.getKey().longValue();
            } else {
                sessionIdForOrder = sessions.getFirst();
            }
        } else {
            tableIdForOrder = null;
            partySizeForOrder = null;
            sessionIdForOrder = null;
        }
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        final CouponService.Applied appliedCoupon = coupon;
        final Long orderScheduledInSeconds = scheduledInSeconds;
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                ORDER_INSERT,
                Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, customer.id());
            statement.setLong(2, request.restaurantId());
            if (deliveryOrder) statement.setLong(3, zoneId); else statement.setNull(3, java.sql.Types.BIGINT);
            if (deliveryOrder) statement.setLong(4, request.addressId()); else statement.setNull(4, java.sql.Types.BIGINT);
            statement.setString(5, addressText);
            statement.setLong(6, finalSubtotal);
            statement.setLong(7, fee);
            statement.setLong(8, discount);
            if (appliedCoupon == null) statement.setNull(9, java.sql.Types.VARCHAR); else statement.setString(9, appliedCoupon.code());
            statement.setLong(10, payable);
            if (distanceMeters == null) statement.setNull(11, java.sql.Types.INTEGER); else statement.setLong(11, distanceMeters);
            if (durationSeconds == null) statement.setNull(12, java.sql.Types.INTEGER); else statement.setLong(12, durationSeconds);
            statement.setNull(13, java.sql.Types.TIMESTAMP); // gravado logo abaixo, relativo ao NOW() do banco
            statement.setString(14, orderType);
            if (tableIdForOrder == null) statement.setNull(15, java.sql.Types.BIGINT); else statement.setLong(15, tableIdForOrder);
            if (partySizeForOrder == null) statement.setNull(16, java.sql.Types.INTEGER); else statement.setInt(16, partySizeForOrder);
            statement.setLong(17, serviceFee);
            if (sessionIdForOrder == null) statement.setNull(18, java.sql.Types.BIGINT); else statement.setLong(18, sessionIdForOrder);
            statement.setLong(19, tip);
            String contact = contactPhoneFor(deliveryOrder, request.contactPhone());
            if (contact == null) statement.setNull(20, java.sql.Types.VARCHAR); else statement.setString(20, contact);
            return statement;
        }, key);
        long orderId = key.getKey().longValue();
        if (wantsDeliveryCode(deliveryOrder, restaurants.getFirst())) {
            jdbc.update("UPDATE orders SET delivery_code = ? WHERE id = ?", DeliveryCode.generate(), orderId);
        }
        String customerNote = OrderNotes.order(request.customerNote());
        if (customerNote != null) jdbc.update("UPDATE orders SET customer_note = ? WHERE id = ?", customerNote, orderId);
        Integer estimated = estimatedMinutes(restaurants.getFirst(), deliveryOrder ? address : null);
        if (estimated != null) jdbc.update("UPDATE orders SET estimated_minutes = ? WHERE id = ?", estimated, orderId);
        if (orderScheduledInSeconds != null) {
            jdbc.update("UPDATE orders SET scheduled_at = DATE_ADD(NOW(), INTERVAL ? SECOND) WHERE id = ?", orderScheduledInSeconds, orderId);
        }
        if (campaign != null) jdbc.update("UPDATE orders SET campaign_id = ?, campaign_name = ?, campaign_discount_cents = ? WHERE id = ?",
            campaign.campaignId(), campaign.name(), campaignDiscount, orderId);
        for (var item : request.items()) {
            long variationId = item.variationId() == null ? 0 : item.variationId();
            String lineKey = item.lineKey();
            String itemNote = OrderNotes.item(item.note());
            Map<String, Object> product = products.get(item.productId());
            String variationName = variationId == 0 ? null : (String) variations.get(variationId).get("name");
            GeneratedKeyHolder itemKey = new GeneratedKeyHolder();
            jdbc.update(connection -> {
                PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO order_items (order_id, product_id, variation_id, name, variation_name, quantity, unit_price_cents, note) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS
                );
                statement.setLong(1, orderId);
                statement.setLong(2, item.productId());
                if (variationId == 0) statement.setNull(3, java.sql.Types.BIGINT); else statement.setLong(3, variationId);
                statement.setString(4, (String) product.get("name"));
                if (variationName == null) statement.setNull(5, java.sql.Types.VARCHAR); else statement.setString(5, variationName);
                statement.setInt(6, item.quantity());
                statement.setLong(7, unitPrices.get(lineKey));
                if (itemNote.isEmpty()) statement.setNull(8, java.sql.Types.VARCHAR); else statement.setString(8, itemNote);
                return statement;
            }, itemKey);
            long orderItemId = itemKey.getKey().longValue();
            for (Map<String, Object> addon : addonsByLine.getOrDefault(lineKey, List.of())) {
                jdbc.update("INSERT INTO order_item_addons (order_item_id, addon_id, name, price_cents) VALUES (?, ?, ?, ?)",
                    orderItemId, ((Number) addon.get("id")).longValue(), (String) addon.get("name"), ((Number) addon.get("price_cents")).longValue());
            }
            if (product.get("stock") != null) {
                jdbc.update("UPDATE products SET stock = stock - ? WHERE id = ?", item.quantity(), item.productId());
            }
        }
        jdbc.update("INSERT INTO order_events (order_id, actor_id, from_status, to_status) VALUES (?, ?, NULL, ?)", orderId, customer.id(), "placed");
        payments.create(orderId, request.paymentMethod(), request.modality(), payable, request.changeForCents());
        notifications.notifyRestaurant(request.restaurantId(), "order_placed", "Novo pedido #" + orderId, "Aguardando aceite do restaurante.", orderId);
        if (coupon != null) couponService.consume(coupon.couponId());
        Map<String, Object> created = new LinkedHashMap<>();
        created.put("id", orderId);
        created.put("status", "placed");
        created.put("orderType", orderType);
        created.put("subtotalCents", subtotal);
        created.put("deliveryFeeCents", fee);
        created.put("discountCents", discount);
        if (campaign != null) {
            created.put("campaignId", campaign.campaignId());
            created.put("campaignName", campaign.name());
            created.put("campaignDiscountCents", campaignDiscount);
        }
        if (coupon != null)         created.put("couponCode", coupon.code());
        created.put("totalCents", payable);
        if (serviceFee > 0) created.put("serviceFeeCents", serviceFee);
        if (tip > 0) created.put("tipCents", tip);
        if (sessionIdForOrder != null) created.put("tableSessionId", sessionIdForOrder);
        if (orderScheduledInSeconds != null) created.put("scheduledAt", scheduledAt.atZone(zone).toInstant().toString());
        created.put("address", addressText);
        created.put("paymentMethod", request.paymentMethod());
        created.put("distanceMeters", distanceMeters);
        created.put("durationSeconds", durationSeconds);
        // Retirada e consumo no local não têm estimativa de entrega (`estimate` é nulo nessas
        // modalidades): sem esta guarda o checkout dessas duas modalidades respondia 500.
        if (estimate != null) created.put("feeMode", estimate.feeMode());
        return created;
    }

    static final String ORDER_BASE_SQL = "SELECT o.id, o.status, o.order_type, o.table_id, t.number AS table_number, o.party_size, o.subtotal_cents, o.delivery_fee_cents, o.discount_cents, o.total_cents, o.delivery_address_text, o.customer_note, o.estimated_minutes, o.restaurant_id, o.courier_id, o.scheduled_at, o.created_at, o.updated_at, o.delivery_code IS NOT NULL AS has_delivery_code, r.name AS restaurant_name, c.name AS customer_name, p.method AS payment_method, p.modality AS payment_modality, p.status AS payment_status, p.amount_due_cents AS payment_due_cents"
        + ", p.raw_status AS payment_raw_status, "
        // Resumo curto dos itens ("2× Burger (sem cebola) · 1× Suco") para o quadro da cozinha ler sem abrir o pedido.
        + "(SELECT GROUP_CONCAT(CONCAT(oi.quantity, '× ', oi.name, IF(oi.note IS NULL, '', CONCAT(' (', oi.note, ')'))) ORDER BY oi.id SEPARATOR ' · ') FROM order_items oi WHERE oi.order_id = o.id) AS items_summary, "
        + "CASE WHEN o.status = 'placed' AND p.modality = 'online' AND p.status IN ('pending', 'rejected', 'cancelled') THEN o.created_at + INTERVAL 15 MINUTE END AS pay_deadline, "
        + "CASE WHEN o.status = 'placed' THEN " + expiryClock("o") + " + INTERVAL 15 MINUTE END AS accept_deadline"
        + " FROM orders o JOIN restaurants r ON r.id = o.restaurant_id LEFT JOIN users c ON c.id = o.customer_id LEFT JOIN order_payments p ON p.order_id = o.id LEFT JOIN restaurant_tables t ON t.id = o.table_id ";
    private static final String TERMINAL = "'delivered','rejected','cancelled','expired','failed','completed'";
    private static final int ACTIVE_LIMIT = 200;
    private static final int HISTORY_LIMIT = 100;

    /**
     * O endereço com as condições da loja no bairro, nos nomes que o cálculo da taxa e do mínimo já usa.
     * Sem taxa por km: vale a taxa fixa da loja (decisão de 09/11).
     */
    static Map<String, Object> withDeliveryTerms(Map<String, Object> address, Map<String, Object> terms) {
        Map<String, Object> merged = new HashMap<>(address);
        merged.put("delivery_fee_cents", terms.get("fee_cents"));
        merged.put("base_fee_cents", null);
        merged.put("per_km_cents", null);
        merged.put("minimum_order_cents", terms.get("minimum_order_cents"));
        merged.put("delivery_minutes", terms.get("delivery_minutes"));
        return merged;
    }

    /** Estimativa do pedido: preparo da loja mais o deslocamento da loja até o bairro (só na entrega). */
    static Integer estimatedMinutes(Map<String, Object> restaurant, Map<String, Object> address) {
        if (!(restaurant.get("prep_minutes") instanceof Number prep)) return null;
        int travel = address != null && address.get("delivery_minutes") instanceof Number minutes ? minutes.intValue() : 0;
        return prep.intValue() + travel;
    }

    /** Pedidos em andamento do escopo, do mais novo para o mais antigo (lista da consulta automática). */
    static String activeListSql(String scopeWhere) {
        return ORDER_BASE_SQL + "WHERE " + scopeWhere + " AND o.status NOT IN (" + TERMINAL + ") ORDER BY o.id DESC LIMIT " + ACTIVE_LIMIT;
    }

    /**
     * Últimos pedidos encerrados do escopo. Para a loja, o banco precisa andar pelo índice
     * (restaurant_id, id) — V081 —, senão varre a tabela inteira de trás para frente (teste de carga de 11/11).
     */
    static String terminalListSql(String scopeWhere) {
        return ORDER_BASE_SQL + "WHERE " + scopeWhere + " AND o.status IN (" + TERMINAL + ") ORDER BY o.id DESC LIMIT " + HISTORY_LIMIT;
    }

    public List<Map<String, Object>> list(User user) {
        Scope scope = scope(user);
        List<Map<String, Object>> active = jdbc.queryForList(activeListSql(scope.where()), scope.args().toArray());
        List<Map<String, Object>> terminal = jdbc.queryForList(terminalListSql(scope.where()), scope.args().toArray());
        List<Map<String, Object>> merged = new ArrayList<>(active);
        merged.addAll(terminal);
        merged.sort((a, b) -> Long.compare(((Number) b.get("id")).longValue(), ((Number) a.get("id")).longValue()));
        return withPaymentTexts(merged);
    }

    public Map<String, Object> history(User user, String status, Long after, int limit) {
        Scope scope = scope(user);
        StringBuilder sql = new StringBuilder(ORDER_BASE_SQL + "WHERE " + scope.where() + " AND o.status IN (" + TERMINAL + ")");
        List<Object> args = new ArrayList<>(scope.args());
        if (status != null && !status.isBlank()) {
            if (!TERMINAL.contains("'" + status + "'")) throw new ApiException(400, "Filtro de status inválido");
            sql.append(" AND o.status = ?");
            args.add(status);
        }
        if (after != null) {
            sql.append(" AND o.id < ?");
            args.add(after);
        }
        sql.append(" ORDER BY o.id DESC LIMIT ").append(limit + 1);
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        boolean hasMore = rows.size() > limit;
        List<Map<String, Object>> items = hasMore ? rows.subList(0, limit) : rows;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", withPaymentTexts(items));
        result.put("nextCursor", hasMore ? ((Number) items.getLast().get("id")).longValue() : null);
        return result;
    }

    // Busca de um pedido pelo número no painel, para achar o que já saiu da janela do `list`
    // (ACTIVE_LIMIT/HISTORY_LIMIT). Mesmo formato de linha e mesmo escopo do `list`: fora do
    // escopo do papel responde 404, sem revelar que o pedido existe.
    public Map<String, Object> lookup(User user, long orderId) {
        Scope scope = scope(user);
        List<Object> args = new ArrayList<>(scope.args());
        args.add(orderId);
        List<Map<String, Object>> rows = jdbc.queryForList(ORDER_BASE_SQL + "WHERE " + scope.where() + " AND o.id = ?", args.toArray());
        if (rows.isEmpty()) throw new ApiException(404, "Pedido não encontrado");
        return withPaymentTexts(rows).getFirst();
    }

    /** Motivo da recusa em português na linha da listagem (o código cru fica em `payment_raw_status`). */
    private static List<Map<String, Object>> withPaymentTexts(List<Map<String, Object>> rows) {
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            copy.put("payment_rejection_message", "rejected".equals(row.get("payment_status"))
                ? com.foodie.api.payments.PaymentDisplay.rejectionMessage((String) row.get("payment_raw_status")) : null);
            result.add(copy);
        }
        return result;
    }

    private record Scope(String where, List<Object> args) {}

    private static Scope scope(User user) {
        return switch (user.role()) {
            case "customer" -> new Scope("o.customer_id = ?", List.of(user.id()));
            case "restaurant", "kitchen" -> new Scope("o.restaurant_id = ?", List.of(user.restaurantId() == null ? -1L : user.restaurantId()));
            case "courier" -> new Scope("o.courier_id = ?", List.of(user.id()));
            default -> new Scope("1 = 1", List.of());
        };
    }

    public Map<String, Object> detail(User user, long orderId) {
        List<Map<String, Object>> orders = jdbc.queryForList(
            "SELECT o.*, r.name AS restaurant_name FROM orders o JOIN restaurants r ON r.id = o.restaurant_id WHERE o.id = ?", orderId);
        if (orders.isEmpty()) throw new ApiException(404, "Pedido não encontrado");
        Map<String, Object> order = orders.getFirst();
        checkAccess(user, order);
        Map<String, Object> result = new LinkedHashMap<>(order);
        // O código só sai pelo endpoint do cliente; `has_delivery_code` basta para as telas saberem que existe.
        result.put("has_delivery_code", order.get("delivery_code") != null);
        result.remove("delivery_code");
        result.remove("delivery_code_attempts");
        result.put("items", jdbc.queryForList(
            "SELECT oi.id, oi.name, oi.variation_name, oi.note, oi.quantity, oi.unit_price_cents, "
                + "(SELECT GROUP_CONCAT(oia.name SEPARATOR ', ') FROM order_item_addons oia WHERE oia.order_item_id = oi.id) AS addons "
                + "FROM order_items oi WHERE oi.order_id = ?", orderId));
        result.put("history", jdbc.queryForList("SELECT from_status, to_status, reason, created_at FROM order_events WHERE order_id = ? ORDER BY id", orderId));
        result.put("payment", payments.detail(orderId, "customer".equals(user.role())));
        return result;
    }

    private static final Set<String> CODE_VISIBLE = Set.of("placed", "accepted", "ready", "assigned", "picked_up");

    /** O cliente dono do pedido lê o código enquanto o pedido está ativo; ninguém mais, nunca (entregador, parte B). */
    public Map<String, Object> deliveryCodeFor(User viewer, long orderId) {
        if (!"customer".equals(viewer.role())) throw new ApiException(403, "Acesso não autorizado");
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT status, delivery_code FROM orders WHERE id = ? AND customer_id = ? AND delivery_code IS NOT NULL", orderId, viewer.id());
        if (rows.isEmpty() || !CODE_VISIBLE.contains((String) rows.getFirst().get("status"))) throw new ApiException(404, "Pedido não encontrado");
        return Map.of("code", rows.getFirst().get("delivery_code"));
    }

    @Transactional(noRollbackFor = DeliveryCodeException.class)
    public Map<String, Object> changeStatus(User user, long orderId, String action, Long courierId, String reason) {
        return changeStatus(user, orderId, action, courierId, reason, null, null);
    }

    // A tentativa de código errada é gravada antes do 409 e a transação NÃO a desfaz (noRollbackFor).
    @Transactional(noRollbackFor = DeliveryCodeException.class)
    public Map<String, Object> changeStatus(User user, long orderId, String action, Long courierId, String reason,
                                            String deliveryCode, String failureReason) {
        List<Map<String, Object>> orders = jdbc.queryForList("SELECT id, customer_id, restaurant_id, courier_id, status, order_type, coupon_code, delivery_code, delivery_code_attempts FROM orders WHERE id = ? FOR UPDATE", orderId);
        if (orders.isEmpty()) throw new ApiException(404, "Pedido não encontrado");
        Map<String, Object> order = orders.getFirst();
        checkAccess(user, order);
        String current = (String) order.get("status");
        OrderWorkflow.Transition transition = OrderWorkflow.resolve(current, action, user.role());
        requireOrderTypeAllows(action, (String) order.get("order_type"));
        String trimmed = reason == null ? null : reason.strip();
        String failureCode = null;
        if ("fail".equals(action) && "courier".equals(user.role())) {
            DeliveryFailureReason failure = failureReason == null || failureReason.isBlank()
                ? DeliveryFailureReason.OTHER : DeliveryFailureReason.fromCode(failureReason);
            trimmed = DeliveryFailureReason.compose(failure, reason);
            failureCode = failure.code();
        }
        if (transition.requiresReason() && (trimmed == null || trimmed.length() < 3)) {
            throw new ApiException(400, "Informe o motivo (3 a 255 caracteres)");
        }
        String next = transition.nextStatus();
        if ("deliver".equals(action) && !"paid".equals(payments.status(orderId))) {
            throw new ApiException(409, "Confirme o recebimento do pagamento antes de concluir a entrega");
        }
        // Retirada, balcão e mesa: o painel já só oferecia "Concluir" com o pagamento recebido, mas a cozinha
        // (KDS) concluía pelo servidor sem ele, e o pedido terminava `completed` com o dinheiro pendente.
        if ("complete".equals(action) && !"paid".equals(payments.status(orderId))) {
            throw new ApiException(409, "Confirme o recebimento do pagamento antes de concluir o pedido");
        }
        // "Pagar agora" ainda não pago: a loja vê o pedido (decisão de 08/10), mas não aceita nem prepara sem o
        // dinheiro (spec de 11/10/2026, regra 3). Recusar continua liberado.
        if ("accept".equals(action) && payments.awaitingOnlinePayment(orderId)) {
            throw new ApiException(409, "Aguardando o pagamento do cliente");
        }
        String deliveryProof = null;
        if ("deliver".equals(action)) {
            if (order.get("delivery_code") instanceof String expected) {
                int attempts = ((Number) order.get("delivery_code_attempts")).intValue();
                if (attempts >= DeliveryCode.MAX_ATTEMPTS) {
                    throw new DeliveryCodeException("Confirmação por código bloqueada. Registre a falha da entrega com o motivo.");
                }
                if (!DeliveryCode.matches(expected, deliveryCode)) {
                    jdbc.update("UPDATE orders SET delivery_code_attempts = delivery_code_attempts + 1 WHERE id = ?", orderId);
                    int left = DeliveryCode.attemptsLeft(attempts + 1);
                    throw new DeliveryCodeException(left == 0
                        ? "Código incorreto. Confirmação por código bloqueada. Registre a falha da entrega com o motivo."
                        : "Código incorreto. Restam " + left + (left == 1 ? " tentativa." : " tentativas."));
                }
                deliveryProof = "Entrega confirmada por código";
            } else {
                deliveryProof = "Entrega sem código";
            }
        }
        if ("assign".equals(action)) {
            if (courierId == null || courierId < 1) throw new ApiException(400, "Selecione um entregador");
            // O entregador é exclusivo de uma loja (decisão de 08/10/2026): vale também para o suporte.
            Integer courier = jdbc.query("SELECT 1 FROM users WHERE id = ? AND role = 'courier' AND restaurant_id = ? AND suspended_at IS NULL AND courier_approved_at IS NOT NULL",
                rs -> rs.next() ? 1 : null, courierId, number(order, "restaurant_id"));
            if (courier == null) throw new ApiException(400, "Entregador não é da loja, não está aprovado ou está suspenso");
            jdbc.update("UPDATE orders SET status = ?, courier_id = ? WHERE id = ?", next, courierId, orderId);
        } else if (transition.clearsCourier()) {
            jdbc.update("UPDATE orders SET status = ?, courier_id = NULL WHERE id = ?", next, orderId);
        } else {
            jdbc.update("UPDATE orders SET status = ? WHERE id = ?", next, orderId);
        }
        if (failureCode != null) jdbc.update("UPDATE orders SET failure_reason = ? WHERE id = ?", failureCode, orderId);
        if (Set.of("rejected", "cancelled", "expired", "failed").contains(next)) payments.cancelPending(orderId);
        // Pedido morto devolve o uso do cupom (falha na entrega não: segue para o reembolso decidido pela loja).
        if (Set.of("rejected", "cancelled").contains(next) && order.get("coupon_code") instanceof String code) couponService.release(code);
        // Estoque volta só se o pedido morreu antes do preparo (ainda aguardando aceite).
        if ("placed".equals(current) && Set.of("rejected", "cancelled").contains(next)) restoreStock(orderId);
        jdbc.update("INSERT INTO order_events (order_id, actor_id, from_status, to_status, reason) VALUES (?, ?, ?, ?, ?)", orderId, user.id(), current, next, deliveryProof != null ? deliveryProof : trimmed);
        if ("admin".equals(user.role()) && Set.of("cancel", "assign", "unassign").contains(action)) {
            support.recordOrderAction(user, number(order, "restaurant_id"), orderId, action, trimmed);
        }
        notifyTransition(order, orderId, next, courierId);
        rewards.onOrderCompleted(orderId);
        // Pedido pago online que é cancelado/recusado devolve o dinheiro (adendo de 06/10/2026). O estorno no
        // provedor é o ÚLTIMO passo: todo o resto já foi gravado nesta transação, então não sobra passo do
        // banco que possa falhar depois de o dinheiro sair. Se o estorno falhar, a exceção desfaz a transação
        // e o pedido fica como estava — nunca cancelado com o dinheiro retido. `failed` fica de fora: segue
        // para o reembolso decidido pela loja.
        String refundNote = automaticRefundNote(next, user.role());
        boolean paymentRefunded;
        try {
            paymentRefunded = refundNote != null && payments.refundIfPaidOnline(user.id(), orderId, refundNote);
        } catch (ApiException refundFailure) {
            // A mensagem original orienta a loja/suporte ("estorne pelo painel do Mercado Pago"); para o
            // cliente ela não serve. Ele recebe uma mensagem própria e a original vai para o log.
            if (!"customer".equals(user.role())) throw refundFailure;
            log.warn("Estorno automático do pedido #{} falhou no cancelamento pelo cliente: {}", orderId, refundFailure.getMessage());
            throw new ApiException(409, "Não foi possível estornar o pagamento agora. Tente de novo em instantes ou fale com a loja.");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", orderId);
        result.put("status", next);
        if ("assign".equals(action)) result.put("courierId", courierId);
        // A tela do cliente avisa que o dinheiro voltou só quando houve estorno de fato.
        if (paymentRefunded) result.put("paymentRefunded", true);
        return result;
    }

    private static final Set<String> DELIVERY_ACTIONS = Set.of("assign", "unassign", "pickup", "deliver", "fail");

    /**
     * Ações de entrega só valem para pedido de entrega; servir só para consumo no local; concluir só fora da
     * entrega (o mesmo que o app da cozinha mostra). Antes a loja concluía um pedido de entrega direto de
     * "pronto", pulando entregador e confirmação de pagamento.
     */
    static void requireOrderTypeAllows(String action, String orderType) {
        String type = orderType == null ? "delivery" : orderType;
        boolean allowed = switch (action) {
            case "serve" -> "dine_in".equals(type);
            case "complete" -> !"delivery".equals(type);
            default -> !DELIVERY_ACTIONS.contains(action) || "delivery".equals(type);
        };
        if (!allowed) throw new ApiException(409, "Esta ação não se aplica a este tipo de pedido");
    }

    /**
     * Devolve ao estoque o que o pedido tirou. Soma por produto antes: um UPDATE com JOIN atualiza cada
     * produto uma vez só, mesmo que ele apareça em várias linhas (variações diferentes).
     */
    private void restoreStock(long orderId) {
        jdbc.update("UPDATE products p JOIN (SELECT product_id, SUM(quantity) AS quantity FROM order_items WHERE order_id = ? GROUP BY product_id) oi "
            + "ON oi.product_id = p.id SET p.stock = p.stock + oi.quantity WHERE p.stock IS NOT NULL", orderId);
    }

    /** Segundos entre agora e a hora local agendada no fuso da loja; valida a antecedência (15 min a 7 dias). */
    static long scheduleDelaySeconds(LocalDateTime local, ZoneId zone, Instant now) {
        Instant scheduled = local.atZone(zone).toInstant();
        if (!scheduled.isAfter(now.plus(Duration.ofMinutes(15)))) throw new ApiException(400, "Agende com pelo menos 15 minutos de antecedência");
        if (scheduled.isAfter(now.plus(Duration.ofDays(7)))) throw new ApiException(400, "O agendamento é limitado a 7 dias");
        return Duration.between(now, scheduled).getSeconds();
    }

    private static String automaticRefundNote(String next, String role) {
        return switch (next) {
            case "cancelled" -> switch (role) {
                case "customer" -> "Estorno automático: pedido cancelado pelo cliente";
                case "admin" -> "Estorno automático: pedido cancelado pelo suporte";
                case "restaurant", "kitchen" -> "Estorno automático: pedido cancelado pela loja";
                default -> "Estorno automático: pedido cancelado";
            };
            case "rejected" -> "Estorno automático: pedido recusado pela loja";
            // `expired` não chega aqui: nenhuma ação do OrderWorkflow leva a ele; quem expira é `expireOne`.
            default -> null;
        };
    }

    /**
     * Cada pedido vencido expira na sua PRÓPRIA transação (REQUIRES_NEW): a falha no estorno de um pedido
     * desfaz só ele, e nada marca como rollback-only a transação da tarefa agendada.
     */
    static TransactionTemplate expiryTransaction(PlatformTransactionManager transactions) {
        TransactionTemplate template = new TransactionTemplate(transactions);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private static TransactionOperations lazyExpiryTransaction(ObjectProvider<PlatformTransactionManager> transactions) {
        return new TransactionOperations() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                return expiryTransaction(transactions.getObject()).execute(action);
            }
        };
    }

    private void notifyTransition(Map<String, Object> order, long orderId, String next, Long courierId) {
        long customerId = number(order, "customer_id");
        switch (next) {
            case "accepted" -> notifications.notifyUser(customerId, "order_accepted", "Pedido #" + orderId + " aceito", "O restaurante aceitou seu pedido.", orderId);
            case "ready" -> notifications.notifyUser(customerId, "order_ready", "Pedido #" + orderId + " pronto", "Seu pedido está pronto para entrega.", orderId);
            case "assigned" -> {
                if (courierId != null) notifications.notifyUser(courierId, "order_assigned", "Nova entrega #" + orderId, "Um pedido foi atribuído a você.", orderId);
            }
            case "picked_up" -> notifications.notifyUser(customerId, "order_picked_up", "Pedido #" + orderId + " saiu para entrega", "O entregador está a caminho.", orderId);
            case "delivered" -> notifications.notifyUser(customerId, "order_delivered", "Pedido #" + orderId + " entregue", "Bom apetite!", orderId);
            default -> { }
        }
    }

    /**
     * Expira os pedidos sem aceite 15 minutos depois do relógio de {@link #expiryClock}: do pagamento online
     * confirmado, ou da criação (online não pago, que é o prazo para pagar); agendado nunca antes do horário
     * marcado + 15 minutos. Roda na tarefa agendada (OrderExpiryRunner), não nas leituras — revisão de 08/10/2026:
     * dentro das leituras, sem ninguém abrir o painel o pedido pago não expirava nem era estornado, e a leitura
     * de um cliente varria todas as lojas e podia chamar o Mercado Pago.
     */
    public void expireStale() {
        List<Long> stale = jdbc.query("SELECT id FROM orders WHERE status = 'placed' AND " + DUE, (rs, row) -> rs.getLong(1));
        for (Long id : stale) {
            try {
                expiryTx.executeWithoutResult(status -> expireOne(id));
            } catch (RuntimeException error) {
                // Estorno falhou: a transação deste pedido foi desfeita, ele continua `placed` e a próxima
                // rodada tenta de novo — a chave `refund-order-<id>` no provedor torna a repetição segura.
                // Um pedido com problema não trava a expiração dos outros.
                log.warn("Pedido #{} não expirou: estorno automático falhou ({})", id, error.getMessage());
            }
        }
    }

    /**
     * Início dos 15 minutos de um pedido `placed`: o pagamento online confirmado (a loja não perde o tempo que o
     * cliente levou para pagar), senão a criação — e nunca antes do horário marcado do agendado (spec de
     * 11/10/2026, regra 4). Online não pago conta sempre da criação, mesmo agendado: é o prazo para pagar.
     */
    static String expiryClock(String o) {
        return "CASE WHEN EXISTS (SELECT 1 FROM order_payments p2 WHERE p2.order_id = " + o + ".id AND p2.modality = 'online' AND p2.status <> 'paid') THEN " + o + ".created_at ELSE "
            + "GREATEST(COALESCE((SELECT p2.confirmed_at FROM order_payments p2 WHERE p2.order_id = " + o + ".id AND p2.modality = 'online' AND p2.status = 'paid'), "
            + o + ".created_at), COALESCE(" + o + ".scheduled_at, " + o + ".created_at)) END";
    }

    private static final String DUE = expiryClock("orders") + " < (NOW() - INTERVAL 15 MINUTE)";

    private void expireOne(long id) {
        // Trava a linha do pedido e relê: entre a busca dos vencidos e aqui a loja pode ter aceitado. Como
        // `changeStatus` também trava a linha com FOR UPDATE, aceitar e expirar não se intercalam mais —
        // nunca fica pedido aceito com o pagamento estornado. O prazo é recalculado pelo relógio do banco,
        // o mesmo da busca acima.
        // SKIP LOCKED: quem segura a linha pode estar no meio da chamada ao Mercado Pago (cancelamento com
        // estorno). Esperar a trava prenderia a tarefa e uma conexão do pool de 8; linha travada volta vazia e
        // fica para a próxima rodada.
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT status, created_at, scheduled_at, (" + DUE + ") AS due, "
                + "(SELECT p.modality = 'online' AND p.status <> 'paid' FROM order_payments p WHERE p.order_id = orders.id) AS awaiting_payment "
                + "FROM orders WHERE id = ? FOR UPDATE SKIP LOCKED", id);
        if (rows.isEmpty()) return;
        Map<String, Object> order = rows.getFirst();
        if (!"placed".equals(order.get("status")) || !truthy(order.get("due"))) return;
        if (jdbc.update("UPDATE orders SET status = 'expired' WHERE id = ? AND status = 'placed'", id) == 1) {
            payments.cancelPending(id);
            restoreStock(id);
            releaseCoupon(id);
            String motivo = truthy(order.get("awaiting_payment")) ? "Sem pagamento em 15 minutos" : "Sem aceite em 15 minutos";
            jdbc.update("INSERT INTO order_events (order_id, actor_id, from_status, to_status, reason) VALUES (?, NULL, 'placed', 'expired', ?)", id, motivo);
            // Pago online e sem aceite: estorna por último, na mesma transação (falha desfaz a expiração).
            payments.refundIfPaidOnline(null, id, "Estorno automático: pedido expirado sem aceite");
        }
    }

    private void releaseCoupon(long orderId) {
        List<String> code = jdbc.queryForList("SELECT coupon_code FROM orders WHERE id = ? AND coupon_code IS NOT NULL", String.class, orderId);
        if (!code.isEmpty()) couponService.release(code.getFirst());
    }

    private static boolean truthy(Object value) {
        if (value instanceof Boolean flag) return flag;
        return value instanceof Number number && number.intValue() != 0;
    }

    private static void checkAccess(User user, Map<String, Object> order) {
        boolean denied = switch (user.role()) {
            case "customer" -> number(order, "customer_id") != user.id();
            case "restaurant", "kitchen" -> user.restaurantId() == null || number(order, "restaurant_id") != user.restaurantId();
            case "courier" -> order.get("courier_id") == null || number(order, "courier_id") != user.id();
            default -> false;
        };
        if (denied) throw new ApiException(403, "Acesso não autorizado");
    }

    private static long number(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }
}
