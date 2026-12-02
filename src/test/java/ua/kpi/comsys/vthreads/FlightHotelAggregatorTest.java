package ua.kpi.comsys.vthreads;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Один і той самий набір перевірок для всіх трьох реалізацій. */
class FlightHotelAggregatorTest {

    private static final SearchQuery QUERY =
            new SearchQuery("KBP", "LHR", LocalDate.now().plusDays(30));

    static Stream<Arguments> implementations() {
        Function<List<TravelProvider>, CloseableAggregator> threadPool =
                providers -> new ThreadPoolFlightHotelAggregator(providers, 10);
        Function<List<TravelProvider>, CloseableAggregator> completableFuture =
                providers -> new CompletableFutureFlightHotelAggregator(providers, 10);
        Function<List<TravelProvider>, CloseableAggregator> virtualThreads =
                VirtualThreadFlightHotelAggregator::new;
        return Stream.of(
                Arguments.of("ThreadPool", threadPool),
                Arguments.of("CompletableFuture", completableFuture),
                Arguments.of("VirtualThreads", virtualThreads));
    }

    private static TravelProvider working(String name, long delayMs) {
        return new TravelProvider() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public List<TravelOffer> search(SearchQuery query) {
                sleep(delayMs);
                return List.of(new TravelOffer(name, new BigDecimal("100.00"), 4.5, "ok"));
            }
        };
    }

    private static TravelProvider failing(String name) {
        return new TravelProvider() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public List<TravelOffer> search(SearchQuery query) {
                throw new RuntimeException("Provider timeout");
            }
        };
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    @ParameterizedTest(name = "{0}: merges offers of all successful providers")
    @MethodSource("implementations")
    void mergesOffersAndBuildsResult(String name,
                                     Function<List<TravelProvider>, CloseableAggregator> factory) {
        try (CloseableAggregator aggregator =
                     factory.apply(List.of(working("A", 1), working("B", 1), working("C", 1)))) {
            AggregatedResult result = aggregator.aggregateOffers(QUERY);

            assertEquals(3, result.offers().size());
            assertSame(QUERY, result.query());
            assertTrue(result.traceId().startsWith("TRACE-FLIGHT-"));
            assertDoesNotThrow(() -> UUID.fromString(result.traceId().substring("TRACE-FLIGHT-".length())));
            assertTrue(result.executionTimeMs() >= 0);
        }
    }

    @ParameterizedTest(name = "{0}: failed provider is ignored")
    @MethodSource("implementations")
    void ignoresFailedProvider(String name,
                               Function<List<TravelProvider>, CloseableAggregator> factory) {
        try (CloseableAggregator aggregator =
                     factory.apply(List.of(working("A", 1), failing("B"), working("C", 1)))) {
            AggregatedResult result = aggregator.aggregateOffers(QUERY);

            assertEquals(2, result.offers().size());
            assertTrue(result.offers().stream().noneMatch(o -> o.providerName().equals("B")));
        }
    }

    @ParameterizedTest(name = "{0}: all providers failed gives empty list")
    @MethodSource("implementations")
    void returnsEmptyListWhenAllProvidersFail(String name,
                                              Function<List<TravelProvider>, CloseableAggregator> factory) {
        try (CloseableAggregator aggregator =
                     factory.apply(List.of(failing("A"), failing("B"), failing("C")))) {
            AggregatedResult result = aggregator.aggregateOffers(QUERY);

            assertTrue(result.offers().isEmpty());
            assertTrue(result.traceId().startsWith("TRACE-FLIGHT-"));
        }
    }

    @ParameterizedTest(name = "{0}: providers are queried in parallel")
    @MethodSource("implementations")
    void queriesProvidersInParallel(String name,
                                    Function<List<TravelProvider>, CloseableAggregator> factory) {
        try (CloseableAggregator aggregator =
                     factory.apply(List.of(working("A", 300), working("B", 300), working("C", 300)))) {
            AggregatedResult result = aggregator.aggregateOffers(QUERY);

            assertTrue(result.executionTimeMs() >= 290, "too fast: " + result.executionTimeMs());
            // Послідовно було б ~900 мс.
            assertTrue(result.executionTimeMs() < 800, "not parallel: " + result.executionTimeMs());
        }
    }

    @ParameterizedTest(name = "{0}: invalid query throws IllegalArgumentException")
    @MethodSource("implementations")
    void rejectsInvalidQueries(String name,
                               Function<List<TravelProvider>, CloseableAggregator> factory) {
        try (CloseableAggregator aggregator = factory.apply(List.of(working("A", 1)))) {
            LocalDate future = LocalDate.now().plusDays(1);
            assertThrows(IllegalArgumentException.class, () -> aggregator.aggregateOffers(null));
            assertThrows(IllegalArgumentException.class,
                    () -> aggregator.aggregateOffers(new SearchQuery("kbp", "LHR", future)));
            assertThrows(IllegalArgumentException.class,
                    () -> aggregator.aggregateOffers(new SearchQuery("KBP", "KBP", future)));
            assertThrows(IllegalArgumentException.class,
                    () -> aggregator.aggregateOffers(new SearchQuery("KBP", "LHR", LocalDate.now().minusDays(1))));
            assertThrows(IllegalArgumentException.class,
                    () -> aggregator.aggregateOffers(
                            new SearchQuery("KBP", "LHR", LocalDate.now().plusYears(1).plusDays(1))));
        }
    }

    @ParameterizedTest(name = "{0}: close() can be called repeatedly")
    @MethodSource("implementations")
    void closeIsIdempotent(String name,
                           Function<List<TravelProvider>, CloseableAggregator> factory) {
        CloseableAggregator aggregator = factory.apply(List.of(working("A", 1)));
        aggregator.aggregateOffers(QUERY);
        assertDoesNotThrow(aggregator::close);
        assertDoesNotThrow(aggregator::close);
    }

    @ParameterizedTest(name = "{0}: works with the default simulated providers")
    @MethodSource("implementations")
    void worksWithDefaultProviders(String name,
                                   Function<List<TravelProvider>, CloseableAggregator> factory) {
        try (CloseableAggregator aggregator = factory.apply(SimulatedTravelProvider.defaultProviders())) {
            AggregatedResult result = aggregator.aggregateOffers(QUERY);
            assertTrue(result.offers().size() <= 9);
            assertTrue(result.executionTimeMs() >= 190, "latency below 200 ms: " + result.executionTimeMs());
        }
    }
}