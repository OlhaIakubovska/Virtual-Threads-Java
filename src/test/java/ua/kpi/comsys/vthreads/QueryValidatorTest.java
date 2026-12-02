package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class QueryValidatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    private static SearchQuery query(String origin, String destination, LocalDate date) {
        return new SearchQuery(origin, destination, date);
    }

    @Test
    void acceptsValidQuery() {
        assertDoesNotThrow(() -> QueryValidator.validate(query("KBP", "LHR", TODAY.plusDays(10)), TODAY));
    }

    @Test
    void acceptsBoundaryDates() {
        assertDoesNotThrow(() -> QueryValidator.validate(query("KBP", "LHR", TODAY), TODAY));
        assertDoesNotThrow(() -> QueryValidator.validate(query("KBP", "LHR", TODAY.plusYears(1)), TODAY));
    }

    @Test
    void rejectsNullQuery() {
        assertThrows(IllegalArgumentException.class, () -> QueryValidator.validate(null, TODAY));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "KB", "KBPX", "kbp", "Kbp", "K1P", "K P", "123"})
    void rejectsInvalidOrigin(String origin) {
        assertThrows(IllegalArgumentException.class,
                () -> QueryValidator.validate(query(origin, "LHR", TODAY.plusDays(1)), TODAY));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "LH", "LHRX", "lhr", "L2R"})
    void rejectsInvalidDestination(String destination) {
        assertThrows(IllegalArgumentException.class,
                () -> QueryValidator.validate(query("KBP", destination, TODAY.plusDays(1)), TODAY));
    }

    @Test
    void rejectsDestinationEqualToOrigin() {
        assertThrows(IllegalArgumentException.class,
                () -> QueryValidator.validate(query("KBP", "KBP", TODAY.plusDays(1)), TODAY));
    }

    @Test
    void rejectsNullDate() {
        assertThrows(IllegalArgumentException.class,
                () -> QueryValidator.validate(query("KBP", "LHR", null), TODAY));
    }

    @Test
    void rejectsDateInThePast() {
        assertThrows(IllegalArgumentException.class,
                () -> QueryValidator.validate(query("KBP", "LHR", TODAY.minusDays(1)), TODAY));
    }

    @Test
    void rejectsDateMoreThanOneYearAhead() {
        assertThrows(IllegalArgumentException.class,
                () -> QueryValidator.validate(query("KBP", "LHR", TODAY.plusYears(1).plusDays(1)), TODAY));
    }
}