package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Спільні допоміжні операції для всіх трьох реалізацій (Крок 5 + зупинка пулів).
 * Сама логіка конкурентності у кожній реалізації своя.
 */
final class AggregationSupport {

    private static final String TRACE_PREFIX = "TRACE-FLIGHT-";
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 30;

    private AggregationSupport() {
    }

    static AggregatedResult buildResult(SearchQuery query, List<TravelOffer> offers,
                                        long startNanos) {
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
        return new AggregatedResult(
                TRACE_PREFIX + UUID.randomUUID(),
                query,
                List.copyOf(offers),
                elapsedMs);
    }

    /** Graceful-зупинка executor-а: без витоку потоків, з відновленням interrupt-прапора. */
    static void shutdown(ExecutorService executor) {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}