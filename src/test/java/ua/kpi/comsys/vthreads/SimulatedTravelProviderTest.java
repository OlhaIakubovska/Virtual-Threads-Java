package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SimulatedTravelProviderTest {

    private static final SearchQuery QUERY =
            new SearchQuery("KBP", "LHR", LocalDate.now().plusDays(5));

    @Test
    void generatesOffersWithinAllowedRanges() {
        TravelProvider provider = new SimulatedTravelProvider("Test", 0, 1, 0.0);
        BigDecimal min = new BigDecimal("50.00");
        BigDecimal max = new BigDecimal("2500.00");

        for (int i = 0; i < 500; i++) {
            List<TravelOffer> offers = provider.search(QUERY);
            assertFalse(offers.isEmpty());
            for (TravelOffer offer : offers) {
                assertEquals("Test", offer.providerName());
                assertTrue(offer.price().compareTo(min) >= 0 && offer.price().compareTo(max) <= 0,
                        "price out of range: " + offer.price());
                assertTrue(offer.rating() >= 1.0 && offer.rating() <= 5.0,
                        "rating out of range: " + offer.rating());
            }
        }
    }

    @Test
    void alwaysFailsWithProviderTimeoutWhenProbabilityIsOne() {
        TravelProvider provider = new SimulatedTravelProvider("Test", 0, 1, 1.0);
        RuntimeException error = assertThrows(RuntimeException.class, () -> provider.search(QUERY));
        assertEquals("Provider timeout", error.getMessage());
    }

    @Test
    void blocksForAtLeastMinimumLatency() {
        TravelProvider provider = new SimulatedTravelProvider("Test", 50, 60, 0.0);
        long start = System.nanoTime();
        provider.search(QUERY);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertTrue(elapsedMs >= 49, "expected blocking >= 50 ms, got " + elapsedMs);
    }

    @Test
    void defaultProvidersAreTheThreeFromTheSpecification() {
        List<String> names = SimulatedTravelProvider.defaultProviders().stream()
                .map(TravelProvider::name).toList();
        assertEquals(List.of("SkyScanner", "Booking", "Expedia"), names);
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new SimulatedTravelProvider(" ", 1, 2, 0.1));
        assertThrows(IllegalArgumentException.class, () -> new SimulatedTravelProvider("X", 5, 2, 0.1));
        assertThrows(IllegalArgumentException.class, () -> new SimulatedTravelProvider("X", -1, 2, 0.1));
        assertThrows(IllegalArgumentException.class, () -> new SimulatedTravelProvider("X", 1, 2, 1.5));
    }
}