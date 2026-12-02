package ua.kpi.comsys.vthreads;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Імітація зовнішнього провайдера (Крок 3 алгоритму):
 * блокуюче мережеве I/O через {@link Thread#sleep(long)} із випадковою затримкою
 * та збоєм {@code RuntimeException("Provider timeout")} із заданою ймовірністю.
 */
public final class SimulatedTravelProvider implements TravelProvider {

    public static final int DEFAULT_MIN_LATENCY_MS = 200;
    public static final int DEFAULT_MAX_LATENCY_MS = 800;
    public static final double DEFAULT_FAILURE_PROBABILITY = 0.15;

    private static final double MIN_PRICE = 50.00;
    private static final double MAX_PRICE = 2500.00;
    private static final double MIN_RATING = 1.0;
    private static final double MAX_RATING = 5.0;

    private final String name;
    private final int minLatencyMs;
    private final int maxLatencyMs;
    private final double failureProbability;

    public SimulatedTravelProvider(String name) {
        this(name, DEFAULT_MIN_LATENCY_MS, DEFAULT_MAX_LATENCY_MS, DEFAULT_FAILURE_PROBABILITY);
    }

    public SimulatedTravelProvider(String name, int minLatencyMs, int maxLatencyMs,
                                   double failureProbability) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Provider name must not be blank");
        }
        if (minLatencyMs < 0 || maxLatencyMs < minLatencyMs) {
            throw new IllegalArgumentException(
                    "Invalid latency range: [" + minLatencyMs + ", " + maxLatencyMs + "]");
        }
        if (failureProbability < 0.0 || failureProbability > 1.0) {
            throw new IllegalArgumentException(
                    "Failure probability must be in [0, 1], got " + failureProbability);
        }
        this.name = name;
        this.minLatencyMs = minLatencyMs;
        this.maxLatencyMs = maxLatencyMs;
        this.failureProbability = failureProbability;
    }

    /** Три провайдери з методички зі стандартними параметрами затримки та збоїв. */
    public static List<TravelProvider> defaultProviders() {
        return List.of(
                new SimulatedTravelProvider("SkyScanner"),
                new SimulatedTravelProvider("Booking"),
                new SimulatedTravelProvider("Expedia"));
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public List<TravelOffer> search(SearchQuery query) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        try {
            Thread.sleep(random.nextInt(minLatencyMs, maxLatencyMs + 1));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Provider interrupted", e);
        }
        if (random.nextDouble() < failureProbability) {
            throw new RuntimeException("Provider timeout");
        }
        int count = random.nextInt(1, 4);
        List<TravelOffer> offers = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            BigDecimal price = BigDecimal
                    .valueOf(random.nextDouble(MIN_PRICE, MAX_PRICE))
                    .setScale(2, RoundingMode.HALF_UP)
                    .min(BigDecimal.valueOf(MAX_PRICE).setScale(2));
            double rating = BigDecimal
                    .valueOf(random.nextDouble(MIN_RATING, MAX_RATING))
                    .setScale(1, RoundingMode.HALF_UP)
                    .doubleValue();
            offers.add(new TravelOffer(
                    name,
                    price,
                    Math.min(rating, MAX_RATING),
                    "%s -> %s on %s, option #%d".formatted(
                            query.origin(), query.destination(), query.date(), i)));
        }
        return List.copyOf(offers);
    }
}