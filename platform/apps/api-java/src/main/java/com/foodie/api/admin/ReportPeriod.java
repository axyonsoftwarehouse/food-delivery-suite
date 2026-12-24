package com.foodie.api.admin;

import com.foodie.api.ApiException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Período de um relatório em dias locais. O banco grava em UTC: sem converter, o pedido das 21h30 em
 * Brasília (00h30 UTC) contava no dia seguinte. O filtro usa {@link #start()} e {@link #end()} (fim
 * exclusivo), e o agrupamento por dia usa {@link #local}.
 */
public record ReportPeriod(LocalDate from, LocalDate to, ZoneId zone) {
    /** Dia dos relatórios da administração, que somam lojas de fusos diferentes (decisão de 23/12/2026). */
    public static final ZoneId PLATFORM_ZONE = ZoneId.of("America/Sao_Paulo");

    private static final DateTimeFormatter SQL = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);

    /** Sem datas, os últimos 30 dias até hoje no fuso do relatório. */
    public static ReportPeriod resolve(String from, String to, ZoneId zone) {
        LocalDate end = blank(to) ? LocalDate.now(zone) : parse(to);
        LocalDate start = blank(from) ? end.minusDays(29) : parse(from);
        if (start.isAfter(end)) throw new ApiException(400, "Período inválido");
        if (start.plusYears(2).isBefore(end)) throw new ApiException(400, "Período muito longo");
        return new ReportPeriod(start, end, zone);
    }

    /** Primeiro instante do período, em UTC. */
    public String start() {
        return startOf(from, zone);
    }

    /** Primeiro instante depois do período, em UTC: compare com {@code <}. */
    public String end() {
        return startOf(to.plusDays(1), zone);
    }

    /**
     * Expressão SQL com a coluna (UTC) na hora local. A diferença vem do Java, e não de {@code CONVERT_TZ}
     * com o nome do fuso, que devolve NULL se o banco não tiver as tabelas de fuso. Vale uma diferença só
     * para o período inteiro: o Brasil não tem horário de verão desde 2019.
     */
    public String local(String column) {
        int seconds = zone.getRules().getOffset(from.atStartOfDay(zone).toInstant()).getTotalSeconds();
        return "DATE_ADD(" + column + ", INTERVAL " + seconds + " SECOND)";
    }

    /** Início do dia em UTC, para filtros em que a data é opcional; sem data, {@code null}. */
    public static String startOrNull(String from, ZoneId zone) {
        return blank(from) ? null : startOf(parse(from), zone);
    }

    /** Fim exclusivo do dia em UTC, para filtros em que a data é opcional; sem data, {@code null}. */
    public static String endOrNull(String to, ZoneId zone) {
        return blank(to) ? null : startOf(parse(to).plusDays(1), zone);
    }

    public static String startOf(LocalDate day, ZoneId zone) {
        return SQL.format(day.atStartOfDay(zone));
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static LocalDate parse(String value) {
        try {
            return LocalDate.parse(value.strip());
        } catch (DateTimeParseException error) {
            throw new ApiException(400, "Data inválida");
        }
    }
}
