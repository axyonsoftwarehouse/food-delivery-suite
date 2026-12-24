package com.foodie.api.admin;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Indicadores e séries do painel administrativo (E04). */
@Service
public class DashboardService {
    private static final String COMPLETED = "('delivered','completed','served')";
    private static final String CANCELED = "('cancelled','rejected','expired','failed')";

    private final JdbcTemplate jdbc;

    public DashboardService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> summary(String from, String to, Long zoneId) {
        ReportPeriod range = ReportPeriod.resolve(from, to, ReportPeriod.PLATFORM_ZONE);
        String f = range.start();
        String t = range.end();
        String day = "DATE(" + range.local("created_at") + ")";
        String zone = zoneId == null ? "" : " AND zone_id = ?";
        List<Object> scoped = zoneId == null ? List.of(f, t) : List.of(f, t, zoneId);

        Map<String, Object> cards = new LinkedHashMap<>();
        Map<String, Object> totals = jdbc.queryForMap(
            "SELECT COUNT(*) AS orders, COALESCE(SUM(status='placed'),0) AS placed, "
                + "COALESCE(SUM(status IN " + COMPLETED + "),0) AS completed, "
                + "COALESCE(SUM(status IN " + CANCELED + "),0) AS canceled, "
                + "COALESCE(SUM(" + Revenue.counts("orders") + "),0) AS billed, "
                + "COALESCE(SUM(CASE WHEN " + Revenue.counts("orders") + " THEN total_cents ELSE 0 END),0) AS revenue "
                + "FROM orders WHERE created_at >= ? AND created_at < ?" + zone,
            scoped.toArray());
        long revenue = number(totals.get("revenue"));
        long billed = number(totals.get("billed"));
        cards.put("orders", number(totals.get("orders")));
        cards.put("placed", number(totals.get("placed")));
        cards.put("completed", number(totals.get("completed")));
        cards.put("canceled", number(totals.get("canceled")));
        cards.put("revenueCents", revenue);
        cards.put("averageTicketCents", billed == 0 ? 0 : revenue / billed);
        cards.put("newCustomers", number(jdbc.queryForMap(
            "SELECT COUNT(*) AS value FROM users WHERE role='customer' AND created_at >= ? AND created_at < ?",
            f, t).get("value")));
        cards.put("activeCouriers", number(jdbc.queryForMap(
            "SELECT COUNT(DISTINCT courier_id) AS value FROM orders WHERE courier_id IS NOT NULL AND created_at >= ? AND created_at < ?" + zone,
            scoped.toArray()).get("value")));

        Map<String, Long> byStatus = new LinkedHashMap<>();
        jdbc.query("SELECT status, COUNT(*) AS value FROM orders WHERE created_at >= ? AND created_at < ?" + zone + " GROUP BY status",
            rs -> { byStatus.put(rs.getString("status"), rs.getLong("value")); }, scoped.toArray());
        cards.put("byStatus", byStatus);

        Map<LocalDate, Long> ordersByDay = new LinkedHashMap<>();
        jdbc.query("SELECT " + day + " AS day, COUNT(*) AS value FROM orders WHERE created_at >= ? AND created_at < ?" + zone + " GROUP BY " + day,
            rs -> { ordersByDay.put(rs.getDate("day").toLocalDate(), rs.getLong("value")); }, scoped.toArray());
        Map<LocalDate, Long> revenueByDay = new LinkedHashMap<>();
        jdbc.query("SELECT " + day + " AS day, COALESCE(SUM(CASE WHEN " + Revenue.counts("orders") + " THEN total_cents ELSE 0 END),0) AS value "
                + "FROM orders WHERE created_at >= ? AND created_at < ?" + zone + " GROUP BY " + day,
            rs -> { revenueByDay.put(rs.getDate("day").toLocalDate(), rs.getLong("value")); }, scoped.toArray());
        Map<LocalDate, Long> usersByDay = new LinkedHashMap<>();
        jdbc.query("SELECT " + day + " AS day, COUNT(*) AS value FROM users WHERE role='customer' AND created_at >= ? AND created_at < ? GROUP BY " + day,
            rs -> { usersByDay.put(rs.getDate("day").toLocalDate(), rs.getLong("value")); }, f, t);

        List<Map<String, Object>> byDay = new ArrayList<>();
        for (LocalDate date = range.from(); !date.isAfter(range.to()); date = date.plusDays(1)) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("day", date.toString());
            entry.put("orders", ordersByDay.getOrDefault(date, 0L));
            entry.put("revenueCents", revenueByDay.getOrDefault(date, 0L));
            entry.put("newUsers", usersByDay.getOrDefault(date, 0L));
            byDay.add(entry);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("range", Map.of("from", range.from().toString(), "to", range.to().toString()));
        result.put("cards", cards);
        result.put("byDay", byDay);
        result.put("topRestaurants", topRestaurants(f, t, zoneId));
        result.put("topProducts", topProducts(f, t, zoneId));
        result.put("topZones", topZones(f, t, zoneId));
        result.put("topCustomers", topCustomers(f, t, zoneId));
        return result;
    }

    private List<Map<String, Object>> topRestaurants(String f, String t, Long zoneId) {
        return jdbc.queryForList("SELECT r.id AS id, r.name AS name, COUNT(*) AS orders, "
            + "COALESCE(SUM(CASE WHEN " + Revenue.counts("o") + " THEN o.total_cents ELSE 0 END),0) AS revenue "
            + "FROM orders o JOIN restaurants r ON r.id = o.restaurant_id "
            + "WHERE o.created_at >= ? AND o.created_at < ?" + zoneFilter(zoneId) + " "
            + "GROUP BY r.id, r.name ORDER BY orders DESC, revenue DESC LIMIT 5", args(f, t, zoneId));
    }

    private List<Map<String, Object>> topProducts(String f, String t, Long zoneId) {
        return jdbc.queryForList("SELECT p.id AS id, p.name AS name, SUM(oi.quantity) AS quantity, "
            + "COALESCE(SUM(CASE WHEN " + Revenue.counts("o") + " THEN oi.quantity * oi.unit_price_cents ELSE 0 END),0) AS revenue "
            + "FROM order_items oi JOIN orders o ON o.id = oi.order_id JOIN products p ON p.id = oi.product_id "
            + "WHERE o.created_at >= ? AND o.created_at < ?" + zoneFilter(zoneId) + " "
            + "GROUP BY p.id, p.name ORDER BY quantity DESC LIMIT 5", args(f, t, zoneId));
    }

    private List<Map<String, Object>> topZones(String f, String t, Long zoneId) {
        return jdbc.queryForList("SELECT z.id AS id, z.name AS name, COUNT(*) AS orders, "
            + "COALESCE(SUM(CASE WHEN " + Revenue.counts("o") + " THEN o.total_cents ELSE 0 END),0) AS revenue "
            + "FROM orders o JOIN zones z ON z.id = o.zone_id "
            + "WHERE o.zone_id IS NOT NULL AND o.created_at >= ? AND o.created_at < ?" + zoneFilter(zoneId) + " "
            + "GROUP BY z.id, z.name ORDER BY orders DESC LIMIT 5", args(f, t, zoneId));
    }

    private List<Map<String, Object>> topCustomers(String f, String t, Long zoneId) {
        return jdbc.queryForList("SELECT u.id AS id, u.name AS name, COUNT(*) AS orders, "
            + "COALESCE(SUM(CASE WHEN " + Revenue.counts("o") + " THEN o.total_cents ELSE 0 END),0) AS spend "
            + "FROM orders o JOIN users u ON u.id = o.customer_id "
            + "WHERE o.created_at >= ? AND o.created_at < ?" + zoneFilter(zoneId) + " "
            + "GROUP BY u.id, u.name ORDER BY spend DESC LIMIT 5", args(f, t, zoneId));
    }

    private static String zoneFilter(Long zoneId) {
        return zoneId == null ? "" : " AND o.zone_id = ?";
    }

    private static Object[] args(String f, String t, Long zoneId) {
        return zoneId == null ? new Object[]{f, t} : new Object[]{f, t, zoneId};
    }

    private static long number(Object value) {
        return value == null ? 0L : ((Number) value).longValue();
    }
}
