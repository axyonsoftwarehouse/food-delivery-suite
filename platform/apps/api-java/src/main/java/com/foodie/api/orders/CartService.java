package com.foodie.api.orders;

import com.foodie.api.restaurant.RestaurantVisibility;
import com.foodie.api.ApiException;
import com.foodie.api.auth.Tokens;
import com.foodie.api.auth.User;
import com.foodie.api.catalog.AddonService;
import com.foodie.api.hours.RestaurantHoursService;
import com.foodie.api.settings.SettingsCatalog;
import com.foodie.api.settings.SettingsService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CartService {
    private final JdbcTemplate jdbc;
    private final OrderService orders;
    private final AddonService addonService;
    private final ObjectMapper json;
    private final SettingsService settings;
    private final CampaignService campaigns;
    private final RestaurantHoursService hours;

    public CartService(JdbcTemplate jdbc, OrderService orders, AddonService addonService, ObjectMapper json, SettingsService settings,
                       CampaignService campaigns, RestaurantHoursService hours) {
        this.jdbc = jdbc;
        this.orders = orders;
        this.addonService = addonService;
        this.json = json;
        this.settings = settings;
        this.campaigns = campaigns;
        this.hours = hours;
    }

    /** Leitura pura: não apaga itens. Disponibilidade é marcada no snapshot e validada no checkout. */
    @Transactional(readOnly = true)
    public CartSnapshot get(User customer) {
        return snapshot(customer.id());
    }

    @Transactional
    public Map<String, Object> campaign(User customer) {
        CartSnapshot current = get(customer);
        if (current.items().isEmpty()) return Map.of("discountCents", 0);
        CampaignService.Applied applied = campaigns.best(current.items().getFirst().restaurantId(),
            current.items().stream().map(item -> new CampaignService.Line(item.productId(),
                item.unitPriceCents() * item.quantity())).toList());
        if (applied == null) return Map.of("discountCents", 0);
        return Map.of("campaignId", applied.campaignId(), "name", applied.name(),
            "discountCents", applied.discountCents());
    }

    @Transactional
    public CartSnapshot change(User customer, long productId, long variationId, List<Long> addonIds, String rawNote, int delta) {
        lock(customer.id());
        String addonKey = AddonService.key(addonIds);
        String note = OrderNotes.item(rawNote);
        List<CartRow> current = rows(customer.id());
        CartRow existing = current.stream()
            .filter(row -> row.productId() == productId && row.variationId() == variationId && row.addonKey().equals(addonKey) && row.note().equals(note))
            .findFirst().orElse(null);
        if (delta > 0) {
            long restaurantId = availableRestaurant(productId, variationId);
            addonService.validate(productId, variationId, AddonService.parseKey(addonKey));
            if (!current.isEmpty() && current.getFirst().restaurantId() != restaurantId) {
                throw new ApiException(400, "Um carrinho pode conter pratos de um restaurante por vez");
            }
            if (existing == null && current.size() >= 30) throw new ApiException(400, "O carrinho aceita até 30 itens diferentes");
            if (existing != null && existing.quantity() >= 20) throw new ApiException(400, "Limite de 20 unidades por item");
            if (existing == null) {
                jdbc.update("INSERT INTO cart_items (user_id, product_id, variation_id, addon_key, note, quantity) VALUES (?, ?, ?, ?, ?, 1)", customer.id(), productId, variationId, addonKey, note);
            } else {
                jdbc.update("UPDATE cart_items SET quantity = quantity + 1 WHERE user_id = ? AND product_id = ? AND variation_id = ? AND addon_key = ? AND note = ?", customer.id(), productId, variationId, addonKey, note);
            }
        } else if (existing != null) {
            if (existing.quantity() == 1) {
                jdbc.update("DELETE FROM cart_items WHERE user_id = ? AND product_id = ? AND variation_id = ? AND addon_key = ? AND note = ?", customer.id(), productId, variationId, addonKey, note);
            } else {
                jdbc.update("UPDATE cart_items SET quantity = quantity - 1 WHERE user_id = ? AND product_id = ? AND variation_id = ? AND addon_key = ? AND note = ?", customer.id(), productId, variationId, addonKey, note);
            }
        }
        return snapshot(customer.id());
    }

    /**
     * Troca a observação de uma linha. A observação faz parte da chave, então a linha "muda de chave": se já
     * existe outra com a observação nova, as quantidades se somam (até o limite de 20).
     */
    @Transactional
    public CartSnapshot changeNote(User customer, long productId, long variationId, List<Long> addonIds, String rawNote, String rawNewNote) {
        lock(customer.id());
        String addonKey = AddonService.key(addonIds);
        String note = OrderNotes.item(rawNote);
        String newNote = OrderNotes.item(rawNewNote);
        if (note.equals(newNote)) return snapshot(customer.id());
        List<CartRow> current = rows(customer.id());
        CartRow existing = current.stream()
            .filter(row -> row.productId() == productId && row.variationId() == variationId && row.addonKey().equals(addonKey) && row.note().equals(note))
            .findFirst().orElseThrow(() -> new ApiException(404, "Item não está no carrinho"));
        CartRow target = current.stream()
            .filter(row -> row.productId() == productId && row.variationId() == variationId && row.addonKey().equals(addonKey) && row.note().equals(newNote))
            .findFirst().orElse(null);
        if (target == null) {
            jdbc.update("UPDATE cart_items SET note = ? WHERE user_id = ? AND product_id = ? AND variation_id = ? AND addon_key = ? AND note = ?",
                newNote, customer.id(), productId, variationId, addonKey, note);
        } else {
            jdbc.update("UPDATE cart_items SET quantity = ? WHERE user_id = ? AND product_id = ? AND variation_id = ? AND addon_key = ? AND note = ?",
                Math.min(20, target.quantity() + existing.quantity()), customer.id(), productId, variationId, addonKey, newNote);
            jdbc.update("DELETE FROM cart_items WHERE user_id = ? AND product_id = ? AND variation_id = ? AND addon_key = ? AND note = ?",
                customer.id(), productId, variationId, addonKey, note);
        }
        return snapshot(customer.id());
    }

    /** Remove a linha do carrinho sem se importar com a quantidade atual (idempotente). */
    @Transactional
    public CartSnapshot remove(User customer, long productId, long variationId, List<Long> addonIds, String note) {
        lock(customer.id());
        jdbc.update("DELETE FROM cart_items WHERE user_id = ? AND product_id = ? AND variation_id = ? AND addon_key = ? AND note = ?",
            customer.id(), productId, variationId, AddonService.key(addonIds), OrderNotes.item(note));
        return snapshot(customer.id());
    }

    /**
     * Importa o carrinho montado sem login. Valida tudo antes de gravar; com {@code replace}, só apaga o carrinho
     * da conta se ao menos um item for válido. Sem {@code replace}, um carrinho com linhas não é tocado.
     * {@code skipped} conta todo item de entrada que não virou linha (repetido, indisponível, outra loja, adicional inválido).
     */
    @Transactional
    public ImportResult importItems(User customer, List<CartController.ImportItem> items, boolean replace) {
        lock(customer.id());
        boolean hadRows = !rows(customer.id()).isEmpty();
        if (hadRows && !replace) return new ImportResult(snapshot(customer.id()), 0, 0, false);
        record Valid(long productId, long variationId, String addonKey, String note, int quantity) {}
        List<Valid> valid = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Long restaurantId = null;
        for (var item : items) {
            long variationId = item.variationId() == null ? 0 : item.variationId();
            String addonKey = AddonService.key(item.addonIds());
            String note = OrderNotes.item(item.note());
            if (!seen.add(item.productId() + ":" + variationId + ":" + addonKey + ":" + note)) continue;
            Long currentRestaurant = findAvailableRestaurant(item.productId(), variationId);
            if (currentRestaurant == null || restaurantId != null && !restaurantId.equals(currentRestaurant)) continue;
            try { addonService.validate(item.productId(), variationId, AddonService.parseKey(addonKey)); } catch (ApiException invalid) { continue; }
            restaurantId = currentRestaurant;
            valid.add(new Valid(item.productId(), variationId, addonKey, note, item.quantity()));
        }
        boolean replaced = replace && hadRows && !valid.isEmpty();
        if (replaced) jdbc.update("DELETE FROM cart_items WHERE user_id = ?", customer.id());
        for (Valid line : valid) {
            jdbc.update("INSERT INTO cart_items (user_id, product_id, variation_id, addon_key, note, quantity) VALUES (?, ?, ?, ?, ?, ?)",
                customer.id(), line.productId(), line.variationId(), line.addonKey(), line.note(), line.quantity());
        }
        return new ImportResult(snapshot(customer.id()), valid.size(), items.size() - valid.size(), replaced);
    }

    public String suggestedContactPhone(long customerId) {
        List<String> phones = jdbc.queryForList(
            "SELECT contact_phone FROM orders WHERE customer_id = ? AND contact_phone IS NOT NULL ORDER BY id DESC LIMIT 1", String.class, customerId);
        if (!phones.isEmpty()) return phones.getFirst();
        List<String> own = jdbc.queryForList("SELECT phone FROM users WHERE id = ? AND phone IS NOT NULL", String.class, customerId);
        return own.isEmpty() ? null : own.getFirst().replaceAll("\\D", "");
    }

    @Transactional
    public CartSnapshot clear(User customer) {
        lock(customer.id());
        jdbc.update("DELETE FROM cart_items WHERE user_id = ?", customer.id());
        return new CartSnapshot(List.of(), "");
    }

    @Transactional
    public Map<String, Object> checkout(User customer, Long addressId, long expectedTotalCents, String expectedVersion, String idempotencyKey, String paymentMethod, Integer changeForCents, String modality, String couponCode, String scheduledFor, String orderType, Long tableId, Integer partySize, Integer tipCents, String contactPhone, String customerNote) {
        lock(customer.id());
        String key = idempotencyKey == null ? null : idempotencyKey.trim();
        if (key != null && !key.isEmpty()) {
            List<Map<String, Object>> saved = jdbc.queryForList("SELECT response FROM order_idempotency WHERE customer_id = ? AND idem_key = ?", customer.id(), key);
            if (!saved.isEmpty()) return readResponse((String) saved.getFirst().get("response"));
        }
        if (settings.maintenanceActive()) throw new ApiException(503, settings.maintenanceMessage());
        String type = orderType == null || orderType.isBlank() ? "delivery" : orderType;
        boolean typeEnabled = switch (type) {
            case "delivery" -> settings.bool(SettingsCatalog.ORDER_DELIVERY);
            case "take_away" -> settings.bool(SettingsCatalog.ORDER_TAKEAWAY);
            case "dine_in" -> settings.bool(SettingsCatalog.ORDER_DINE_IN);
            default -> false;
        };
        if (!typeEnabled) throw new ApiException(400, "Tipo de pedido indisponível no momento");
        CartSnapshot current = snapshot(customer.id());
        if (current.items().isEmpty()) throw new ApiException(400, "O carrinho está vazio");
        if (expectedVersion != null && !expectedVersion.isBlank() && !expectedVersion.equals(current.version())) {
            throw new ApiException(409, "O carrinho mudou. Atualize antes de continuar");
        }
        long restaurantId = current.items().getFirst().restaurantId();
        List<OrderController.Item> items = new ArrayList<>();
        for (CartItem item : current.items()) {
            items.add(new OrderController.Item(item.productId(), item.variationId() == 0 ? null : item.variationId(), item.quantity(), item.addonIds().isEmpty() ? null : item.addonIds(), item.note()));
        }
        // Entrega exige o telefone para o entregador falar com quem recebe; os outros tipos ignoram.
        String contact = ContactPhone.requireForDelivery(orderType, contactPhone);
        Map<String, Object> order = orders.create(customer, new OrderController.OrderRequest(restaurantId, addressId, items, paymentMethod, changeForCents, modality, couponCode, scheduledFor, orderType, tableId, partySize, tipCents, contact, customerNote));
        if (((Number) order.get("totalCents")).longValue() != expectedTotalCents) {
            throw new ApiException(409, "O valor do pedido mudou. Atualize o carrinho antes de continuar");
        }
        jdbc.update("DELETE FROM cart_items WHERE user_id = ?", customer.id());
        if (key != null && !key.isEmpty()) {
            try {
                jdbc.update("INSERT INTO order_idempotency (customer_id, idem_key, order_id, response) VALUES (?, ?, ?, ?)",
                    customer.id(), key, ((Number) order.get("id")).longValue(), json.writeValueAsString(order));
            } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
                throw new ApiException(500, "Falha ao registrar idempotência do pedido");
            }
        }
        return order;
    }

    private Map<String, Object> readResponse(String value) {
        try {
            return json.readValue(value, new TypeReference<Map<String, Object>>() {});
        } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
            throw new ApiException(500, "Falha ao recuperar o pedido");
        }
    }

    private void lock(long customerId) {
        jdbc.query("SELECT id FROM users WHERE id = ? FOR UPDATE", rs -> { rs.next(); return null; }, customerId);
    }

    private long availableRestaurant(long productId, long variationId) {
        Long restaurantId = findAvailableRestaurant(productId, variationId);
        if (restaurantId == null) throw new ApiException(400, "Produto indisponível");
        return restaurantId;
    }

    private Long findAvailableRestaurant(long productId, long variationId) {
        Long restaurantId = jdbc.query(
            "SELECT p.restaurant_id FROM products p JOIN restaurants r ON r.id = p.restaurant_id WHERE p.id = ? AND p.available = TRUE AND " + RestaurantVisibility.SELLING,
            rs -> rs.next() ? rs.getLong(1) : null, productId
        );
        if (restaurantId == null) return null;
        if (variationId != 0) {
            Integer variation = jdbc.query(
                "SELECT 1 FROM product_variations WHERE id = ? AND product_id = ? AND available = TRUE",
                rs -> rs.next() ? 1 : null, variationId, productId
            );
            if (variation == null) return null;
        }
        return restaurantId;
    }

    private List<CartRow> rows(long customerId) {
        List<Object> args = new ArrayList<>();
        String localTime = hours.localTimeSql("r.timezone", value -> { args.add(value); return "?"; });
        args.add(customerId);
        return jdbc.query(
            "SELECT ci.product_id, ci.variation_id, ci.addon_key, ci.note, ci.quantity, p.restaurant_id, p.name, p.price_cents, "
                + "v.name AS variation_name, COALESCE(v.price_delta_cents, 0) AS variation_delta_cents, "
                + "p.available AS product_available, " + RestaurantVisibility.SELLING + " AS restaurant_active, "
                + "CASE WHEN ci.variation_id = 0 THEN TRUE ELSE (v.id IS NOT NULL AND v.available = TRUE) END AS variation_available, "
                + "(p.available_from IS NULL OR p.available_until IS NULL OR (" + localTime + ") BETWEEN p.available_from AND p.available_until) AS window_ok, "
                + "p.stock "
                + "FROM cart_items ci JOIN products p ON p.id = ci.product_id "
                + "JOIN restaurants r ON r.id = p.restaurant_id "
                + "LEFT JOIN product_variations v ON v.id = ci.variation_id "
                + "WHERE ci.user_id = ? ORDER BY ci.updated_at, ci.product_id, ci.note",
            (rs, row) -> {
                Object stockValue = rs.getObject("stock");
                Integer stock = stockValue == null ? null : ((Number) stockValue).intValue();
                int quantity = rs.getInt("quantity");
                boolean productAvailable = rs.getBoolean("product_available");
                boolean restaurantActive = rs.getBoolean("restaurant_active");
                boolean variationAvailable = rs.getBoolean("variation_available");
                boolean windowOk = rs.getBoolean("window_ok");
                boolean available = productAvailable && restaurantActive && variationAvailable && windowOk
                    && (stock == null || stock >= quantity);
                String reason = available ? null
                    : !productAvailable || !restaurantActive ? "Produto ou loja indisponível"
                    : !variationAvailable ? "Variação indisponível"
                    : !windowOk ? "Fora do horário de disponibilidade"
                    : "Estoque insuficiente";
                return new CartRow(rs.getLong("product_id"), rs.getLong("variation_id"), rs.getString("addon_key"), rs.getString("note"), quantity,
                    rs.getLong("restaurant_id"), rs.getString("name"), rs.getInt("price_cents"), rs.getString("variation_name"),
                    rs.getInt("variation_delta_cents"), available, reason);
            }, args.toArray());
    }

    private CartSnapshot snapshot(long customerId) {
        List<CartItem> items = new ArrayList<>();
        for (CartRow row : rows(customerId)) {
            List<Long> addonIds = AddonService.parseKey(row.addonKey());
            boolean addonsAvailable = true;
            List<Map<String, Object>> addons;
            try {
                addons = addonService.validate(row.productId(), row.variationId(), addonIds);
            } catch (ApiException invalid) {
                addonsAvailable = false;
                addons = addonService.describe(addonIds);
            }
            long unit = row.priceCents() + row.variationDelta() + addonService.priceCents(addons);
            String reason = row.unavailableReason();
            if (!addonsAvailable) reason = reason == null ? "Adicionais indisponíveis" : reason + "; adicionais indisponíveis";
            items.add(new CartItem(row.productId(), row.variationId(), row.quantity(), row.restaurantId(), row.name(), row.priceCents(),
                row.variationName(), unit, addonIds, addons.stream().map(addon -> (String) addon.get("name")).toList(),
                row.note(), row.available() && addonsAvailable, reason));
        }
        StringBuilder canonical = new StringBuilder();
        for (CartItem item : items) {
            canonical.append(item.productId()).append(':').append(item.variationId()).append(':')
                .append(item.addonIds().stream().map(String::valueOf).reduce((a, b) -> a + "." + b).orElse("")).append(':')
                .append(item.note()).append(':').append(item.quantity()).append(':').append(item.unitPriceCents()).append(';');
        }
        return new CartSnapshot(items, Tokens.hash(canonical.toString()).substring(0, 16));
    }

    record CartRow(long productId, long variationId, String addonKey, String note, int quantity, long restaurantId, String name, int priceCents,
                           String variationName, int variationDelta, boolean available, String unavailableReason) {}
    public record CartItem(long productId, long variationId, int quantity, long restaurantId, String name, int priceCents,
                           String variationName, long unitPriceCents, List<Long> addonIds, List<String> addonNames,
                           String note, boolean available, String unavailableReason) {}
    public record CartSnapshot(List<CartItem> items, String version) {}
    @io.swagger.v3.oas.annotations.media.Schema(name = "CartImportResult")
    public record ImportResult(CartSnapshot cart, int imported, int skipped, boolean replaced) {}
}
