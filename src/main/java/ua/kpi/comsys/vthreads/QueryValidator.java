package ua.kpi.comsys.vthreads;

import java.time.LocalDate;
import java.util.regex.Pattern;

/**
 * Сувора валідація {@link SearchQuery} (Крок 1 алгоритму).
 * Усі порушення — {@link IllegalArgumentException}.
 */
public final class QueryValidator {

    private static final Pattern IATA = Pattern.compile("[A-Z]{3}");

    private QueryValidator() {
    }

    public static void validate(SearchQuery query) {
        validate(query, LocalDate.now());
    }

    /** Варіант із явною «поточною» датою — для детермінованих тестів. */
    static void validate(SearchQuery query, LocalDate today) {
        if (query == null) {
            throw new IllegalArgumentException("Query must not be null");
        }
        requireIata("origin", query.origin());
        requireIata("destination", query.destination());
        if (query.origin().equals(query.destination())) {
            throw new IllegalArgumentException(
                    "Destination must differ from origin: " + query.origin());
        }
        LocalDate date = query.date();
        if (date == null) {
            throw new IllegalArgumentException("Date must not be null");
        }
        LocalDate max = today.plusYears(1);
        // Діапазон з методички: від LocalDate.now() до LocalDate.now().plusYears(1), включно.
        if (date.isBefore(today) || date.isAfter(max)) {
            throw new IllegalArgumentException(
                    "Date must be within [" + today + ", " + max + "], got " + date);
        }
    }

    private static void requireIata(String field, String value) {
        if (value == null || !IATA.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    field + " must be a 3-letter uppercase IATA code, got: " + value);
        }
    }
}