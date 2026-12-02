package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Реалізація 1: класична модель на платформних потоках.
 * Обмежений пул {@link ThreadPoolExecutor} (за замовчуванням 10 потоків ОС).
 * Кожен блокуючий виклик провайдера займає потік пулу на весь час sleep,
 * тому пропускна здатність обмежена розміром пулу.
 */
public final class ThreadPoolFlightHotelAggregator implements CloseableAggregator {

    public static final int DEFAULT_POOL_SIZE = 10;

    private final List<TravelProvider> providers;
    private final ThreadPoolExecutor pool;

    public ThreadPoolFlightHotelAggregator(List<TravelProvider> providers) {
        this(providers, DEFAULT_POOL_SIZE);
    }

    public ThreadPoolFlightHotelAggregator(List<TravelProvider> providers, int poolSize) {
        if (providers == null || providers.isEmpty()) {
            throw new IllegalArgumentException("At least one provider is required");
        }
        if (poolSize < 1) {
            throw new IllegalArgumentException("Pool size must be >= 1, got " + poolSize);
        }
        this.providers = List.copyOf(providers);
        AtomicInteger counter = new AtomicInteger();
        this.pool = new ThreadPoolExecutor(
                poolSize, poolSize,
                0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(),
                runnable -> {
                    Thread thread = new Thread(runnable, "tp-provider-" + counter.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                });
    }

    @Override
    public AggregatedResult aggregateOffers(SearchQuery query) {
        long start = System.nanoTime();
        QueryValidator.validate(query);

        List<Callable<List<TravelOffer>>> tasks = new ArrayList<>(providers.size());
        for (TravelProvider provider : providers) {
            tasks.add(() -> provider.search(query));
        }

        List<TravelOffer> offers = new ArrayList<>();
        try {
            // invokeAll блокує викликача до завершення всіх підзадач (успішних або ні).
            List<Future<List<TravelOffer>>> futures = pool.invokeAll(tasks);
            for (Future<List<TravelOffer>> future : futures) {
                try {
                    offers.addAll(future.get());
                } catch (ExecutionException e) {
                    // Провайдер упав ("Provider timeout") — його результат ігнорується.
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Aggregation interrupted", e);
        }
        return AggregationSupport.buildResult(query, offers, start);
    }

    @Override
    public void close() {
        AggregationSupport.shutdown(pool);
    }
}