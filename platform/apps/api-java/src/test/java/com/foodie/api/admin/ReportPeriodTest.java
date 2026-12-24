package com.foodie.api.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.foodie.api.ApiException;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class ReportPeriodTest {
    private static final ZoneId BRASILIA = ReportPeriod.PLATFORM_ZONE;

    @Test
    void defaultsTo30DaysEndingAtGivenDate() {
        ReportPeriod range = ReportPeriod.resolve(null, "2026-09-27", BRASILIA);
        assertThat(range.from()).isEqualTo(LocalDate.of(2026, 8, 29));
        assertThat(range.to()).isEqualTo(LocalDate.of(2026, 9, 27));
    }

    @Test
    void acceptsExplicitRange() {
        ReportPeriod range = ReportPeriod.resolve("2026-09-01", "2026-09-10", BRASILIA);
        assertThat(range.from()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(range.to()).isEqualTo(LocalDate.of(2026, 9, 10));
    }

    @Test
    void rejectsInvertedRange() {
        assertThatThrownBy(() -> ReportPeriod.resolve("2026-09-10", "2026-09-01", BRASILIA))
            .isInstanceOf(ApiException.class)
            .satisfies(error -> assertThat(((ApiException) error).status()).isEqualTo(400));
    }

    @Test
    void rejectsInvalidDate() {
        assertThatThrownBy(() -> ReportPeriod.resolve("ontem", "2026-09-10", BRASILIA)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> ReportPeriod.startOrNull("ontem", BRASILIA)).isInstanceOf(ApiException.class);
    }

    @Test
    void oDiaLocalComecaETerminaDepoisDaMeiaNoiteEmUtc() {
        ReportPeriod day = ReportPeriod.resolve("2026-12-10", "2026-12-10", BRASILIA);
        assertThat(day.start()).isEqualTo("2026-12-10 03:00:00");
        assertThat(day.end()).isEqualTo("2026-12-11 03:00:00");
        assertThat(day.local("created_at")).isEqualTo("DATE_ADD(created_at, INTERVAL -10800 SECOND)");
        assertThat(ReportPeriod.resolve("2026-12-10", "2026-12-10", ZoneId.of("America/Manaus")).start()).isEqualTo("2026-12-10 04:00:00");
    }

    @Test
    void filtroOpcionalSemDataNaoLimita() {
        assertThat(ReportPeriod.startOrNull(" ", BRASILIA)).isNull();
        assertThat(ReportPeriod.endOrNull(null, BRASILIA)).isNull();
        assertThat(ReportPeriod.endOrNull("2026-12-10", BRASILIA)).isEqualTo("2026-12-11 03:00:00");
    }
}
